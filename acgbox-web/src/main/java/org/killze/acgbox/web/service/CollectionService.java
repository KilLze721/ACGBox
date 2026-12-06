package org.killze.acgbox.web.service;

import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.vo.web.WebCollectionVO;
import org.killze.acgbox.vo.web.WebRatingSummaryVO;
import org.killze.acgbox.web.mapper.PublicCatalogMapper;
import org.killze.acgbox.web.mapper.UserCollectionMapper;
import org.killze.acgbox.web.mapper.UserCollectionMapper.CollectionRow;
import org.killze.acgbox.web.mapper.UserCollectionMapper.RatingSummaryRow;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.List;

/**
 * 公开站本人收藏、个人评分与社区评分聚合。
 *
 * 收藏按账号、作品类型和作品 ID 唯一定位；状态和评分分别写入，
 * 取消收藏时删除整条记录，社区评分只从 user_collection 的有效评分计算。
 */
@Service
public class CollectionService {

    private final PublicCatalogMapper catalogMapper;
    private final UserCollectionMapper collectionMapper;

    public CollectionService(PublicCatalogMapper catalogMapper, UserCollectionMapper collectionMapper) {
        this.catalogMapper = catalogMapper;
        this.collectionMapper = collectionMapper;
    }

    /** 未收藏时返回 status、rating 均为 null。 */
    public WebCollectionVO get(Long userId, CatalogTarget target) {
        requireVisible(target);
        return view(collectionMapper.select(userId, target.type(), target.id()));
    }

    /**
     * 写入收藏状态；status 为 null 表示取消收藏，连同个人评分一起删除。
     * 非空状态保留已有评分，只更新状态和修改时间。
     */
    @Transactional(rollbackFor = Exception.class)
    public WebCollectionVO saveStatus(Long userId, CatalogTarget target, String status) {
        requireVisible(target);
        if (status == null) {
            collectionMapper.delete(userId, target.type(), target.id());
            return new WebCollectionVO(null, null);
        }
        collectionMapper.upsertStatus(userId, target.type(), target.id(), status);
        return view(collectionMapper.select(userId, target.type(), target.id()));
    }

    /**
     * 只更新已有收藏的评分；rating 为 null 表示清除评分并保留收藏。
     * 没有收藏时不新建记录，避免反复提交或旧请求复活已删除的收藏。
     */
    @Transactional(rollbackFor = Exception.class)
    public WebCollectionVO saveRating(Long userId, CatalogTarget target, Integer rating) {
        requireVisible(target);
        if (collectionMapper.updateRating(userId, target.type(), target.id(), rating) == 0) {
            throw new BusinessException("请先收藏作品后再评分");
        }
        return view(collectionMapper.select(userId, target.type(), target.id()));
    }

    /** 社区评分由 PostgreSQL 直接聚合 1 到 10 的有效评分，没有评分时均分为 null。 */
    public WebRatingSummaryVO ratingSummary(CatalogTarget target) {
        requireVisible(target);
        RatingSummaryRow row = collectionMapper.selectRatingSummary(target.type(), target.id());
        if (row == null || row.ratingCount() == 0) {
            return new WebRatingSummaryVO(null, 0, Collections.nCopies(10, 0L));
        }
        List<Long> distribution = List.of(row.score1(), row.score2(), row.score3(), row.score4(),
                row.score5(), row.score6(), row.score7(), row.score8(), row.score9(), row.score10());
        BigDecimal average = row.averageRating() == null ? null
                : row.averageRating().setScale(1, RoundingMode.HALF_UP);
        return new WebRatingSummaryVO(average, row.ratingCount(), distribution);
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
