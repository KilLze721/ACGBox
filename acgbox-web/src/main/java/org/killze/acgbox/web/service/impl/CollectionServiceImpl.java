package org.killze.acgbox.web.service.impl;

import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.vo.web.WebCollectionVO;
import org.killze.acgbox.vo.web.WebRatingSummaryVO;
import org.killze.acgbox.web.mapper.PublicCatalogMapper;
import org.killze.acgbox.web.mapper.UserCollectionMapper;
import org.killze.acgbox.web.mapper.UserCollectionMapper.CollectionRow;
import org.killze.acgbox.web.mapper.UserCollectionMapper.RatingSummaryRow;
import org.killze.acgbox.web.service.CatalogTarget;
import org.killze.acgbox.web.service.CollectionService;
import org.killze.acgbox.web.service.RatingCacheService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Objects;

/**
 * 公开站本人收藏、个人评分与社区评分聚合。
 *
 * 收藏按账号、作品类型和作品 ID 唯一定位；状态和评分可以一次保存，
 * 取消收藏时删除整条记录。只有评分实际变化并在事务提交后才失效社区评分缓存。
 */
@Service
public class CollectionServiceImpl implements CollectionService {

    private final PublicCatalogMapper catalogMapper;
    private final UserCollectionMapper collectionMapper;
    private final RatingCacheService ratingCache;

    public CollectionServiceImpl(PublicCatalogMapper catalogMapper, UserCollectionMapper collectionMapper,
                             RatingCacheService ratingCache) {
        this.catalogMapper = catalogMapper;
        this.collectionMapper = collectionMapper;
        this.ratingCache = ratingCache;
    }

    /** 未收藏时返回 status、rating 均为 null。 */
    @Override
    public WebCollectionVO get(Long userId, CatalogTarget target) {
        requireVisible(target);
        return view(collectionMapper.select(userId, target.type(), target.id()));
    }

    /**
     * 写入收藏状态；status 为 null 表示取消收藏，连同个人评分一起删除。
     * 非空状态保留已有评分，只更新状态和修改时间。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public WebCollectionVO saveStatus(Long userId, CatalogTarget target, String status) {
        requireVisible(target);
        lockWrite(userId, target);
        CollectionRow before = collectionMapper.select(userId, target.type(), target.id());
        if (status == null) {
            collectionMapper.delete(userId, target.type(), target.id());
            invalidateAfterCommit(target, before == null ? null : before.rating(), null);
            return new WebCollectionVO(null, null);
        }
        collectionMapper.upsertStatus(userId, target.type(), target.id(), status);
        return view(collectionMapper.select(userId, target.type(), target.id()));
    }

    /**
     * 只更新已有收藏的评分；rating 为 null 表示清除评分并保留收藏。
     * 没有收藏时不新建记录，避免反复提交或旧请求复活已删除的收藏。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public WebCollectionVO saveRating(Long userId, CatalogTarget target, Integer rating) {
        requireVisible(target);
        lockWrite(userId, target);
        CollectionRow before = collectionMapper.select(userId, target.type(), target.id());
        if (collectionMapper.updateRating(userId, target.type(), target.id(), rating) == 0) {
            throw new BusinessException("请先收藏作品后再评分");
        }
        invalidateAfterCommit(target, before == null ? null : before.rating(), rating);
        return view(collectionMapper.select(userId, target.type(), target.id()));
    }

    /**
     * 一次保存状态和评分：两者都 null 取消收藏；状态非空而评分为 null 表示收藏但不打分
     * （已有评分会被清空）；状态为 null 而评分非空拒绝。写入与缓存失效在同一事务边界内安排。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public WebCollectionVO save(Long userId, CatalogTarget target, String status, Integer rating) {
        requireVisible(target);
        if (status == null && rating != null) {
            throw new BusinessException("取消收藏时不能提交评分");
        }
        lockWrite(userId, target);
        CollectionRow before = collectionMapper.select(userId, target.type(), target.id());
        Integer beforeRating = before == null ? null : before.rating();
        if (status == null) {
            collectionMapper.delete(userId, target.type(), target.id());
            invalidateAfterCommit(target, beforeRating, null);
            return new WebCollectionVO(null, null);
        }
        collectionMapper.save(userId, target.type(), target.id(), status, rating);
        invalidateAfterCommit(target, beforeRating, rating);
        return new WebCollectionVO(status, rating);
    }

    /** 社区评分优先读取缓存，缓存缺失或故障时回退 PostgreSQL；零评分也缓存空聚合。 */
    @Override
    public WebRatingSummaryVO ratingSummary(CatalogTarget target) {
        requireVisible(target);
        RatingSummaryRow row = ratingCache.summary(target.type(), target.id());
        List<Long> distribution = List.of(row.score1(), row.score2(), row.score3(), row.score4(),
                row.score5(), row.score6(), row.score7(), row.score8(), row.score9(), row.score10());
        BigDecimal average = row.averageRating() == null ? null
                : row.averageRating().setScale(1, RoundingMode.HALF_UP);
        return new WebRatingSummaryVO(average, row.ratingCount(), distribution);
    }

    /** 同一账号同一作品使用事务级咨询锁串行，避免并发请求都读到旧评分而漏失效。 */
    private void lockWrite(Long userId, CatalogTarget target) {
        collectionMapper.lockCollection(userId + ":" + target.type() + ":" + target.id());
    }

    /** 只有评分真的变化才失效缓存，并在事务成功提交后执行；纯状态变更不触发。 */
    private void invalidateAfterCommit(CatalogTarget target, Integer beforeRating, Integer afterRating) {
        if (Objects.equals(beforeRating, afterRating)) {
            return;
        }
        Runnable invalidation = () -> ratingCache.invalidate(target.type(), target.id());
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    invalidation.run();
                }
            });
        } else {
            invalidation.run();
        }
    }

    /** 收藏和评分只允许作用于公开作品；隐藏与不存在使用同一提示。 */
    private void requireVisible(CatalogTarget target) {
        if (catalogMapper.selectVisibleWorkId(target.anime(), target.id()) == null) {
            throw new BusinessException("作品不存在或未公开");
        }
    }

    private WebCollectionVO view(CollectionRow row) {
        return row == null ? new WebCollectionVO(null, null) : new WebCollectionVO(row.status(), row.rating());
    }
}
