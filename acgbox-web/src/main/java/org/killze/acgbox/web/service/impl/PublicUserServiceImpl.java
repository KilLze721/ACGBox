package org.killze.acgbox.web.service.impl;

import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.vo.web.WebCollectionListVO;
import org.killze.acgbox.vo.web.WebCollectionPageVO;
import org.killze.acgbox.vo.web.WebCollectionPrivateVO;
import org.killze.acgbox.vo.web.WebCollectionRowVO;
import org.killze.acgbox.vo.web.WebPublicProfileVO;
import org.killze.acgbox.web.mapper.PublicUserMapper;
import org.killze.acgbox.web.mapper.PublicUserMapper.CollectionListRow;
import org.killze.acgbox.web.mapper.PublicUserMapper.ProfileRow;
import org.killze.acgbox.web.service.PublicUserService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;

/**
 * 公开个人主页与收藏列表。
 *
 * 公开资料只输出白名单字段；收藏可见性在服务端先判断，再决定是否查询条目和总数。
 * 本人列表保留已下架作品并标记 available=false，公开列表只统计当前可公开的作品。
 */
@Service
public class PublicUserServiceImpl implements PublicUserService {

    /** 收藏列表固定每页 20 条，不接受客户端调整。 */
    public static final int PAGE_SIZE = 20;

    private static final Set<String> STATUSES = Set.of("WANT", "DOING", "DONE", "ON_HOLD", "DROPPED");

    private final PublicUserMapper mapper;

    public PublicUserServiceImpl(PublicUserMapper mapper) {
        this.mapper = mapper;
    }

    /** 公开主页只返回用户名、昵称、头像和简介，没有资料行时昵称等为空。 */
    @Override
    public WebPublicProfileVO profile(long userId) {
        ProfileRow row = mapper.selectProfile(userId);
        if (row == null) {
            throw new BusinessException("用户不存在或已被禁用");
        }
        return new WebPublicProfileVO(row.username(), row.nickname(), row.avatarUrl(), row.bio());
    }

    /** 本人收藏列表包含本人全部记录，已下架作品保留但不可打开详情。 */
    @Override
    public WebCollectionListVO ownCollections(long userId, int page, String targetType, String status) {
        validate(page, targetType, status);
        return page(userId, page, targetType, status, false);
    }

    /**
     * 公开收藏列表先校验账号和可见性；私密时直接返回 visible=false，
     * 不查询条目、总数或评分，关闭公开后下一次请求立即生效。
     */
    @Override
    public WebCollectionListVO publicCollections(long userId, int page, String targetType, String status) {
        validate(page, targetType, status);
        if (mapper.selectProfile(userId) == null) {
            throw new BusinessException("用户不存在或已被禁用");
        }
        if (!Boolean.TRUE.equals(mapper.selectCollectionPublic(userId))) {
            return new WebCollectionPrivateVO(false);
        }
        return page(userId, page, targetType, status, true);
    }

    private WebCollectionListVO page(long userId, int page, String targetType, String status, boolean publicOnly) {
        long total = mapper.countCollections(userId, targetType, status, publicOnly);
        int totalPages = total == 0 ? 0 : (int) ((total + PAGE_SIZE - 1) / PAGE_SIZE);
        long offset = (long) (page - 1) * PAGE_SIZE;
        List<WebCollectionRowVO> rows = mapper.selectCollections(userId, targetType, status, publicOnly, PAGE_SIZE, offset)
                .stream().map(this::row).toList();
        return new WebCollectionPageVO(true, rows, total, page, PAGE_SIZE, totalPages);
    }

    private WebCollectionRowVO row(CollectionListRow row) {
        return new WebCollectionRowVO(row.targetType(), row.targetId(), row.name(), row.coverUrl(),
                row.status(), row.rating(), row.createdAt(), row.available());
    }

    /** 页码、类型和状态在查询前统一校验，避免把非法筛选带到 SQL。 */
    private void validate(int page, String targetType, String status) {
        if (page < 1) {
            throw new BusinessException("page 必须为大于等于 1 的整数");
        }
        if (targetType != null && !"ANIME".equals(targetType) && !"BOOK".equals(targetType)) {
            throw new BusinessException("targetType 必须为 ANIME 或 BOOK");
        }
        if (status != null && !STATUSES.contains(status)) {
            throw new BusinessException("status 必须为 WANT、DOING、DONE、ON_HOLD 或 DROPPED");
        }
    }
}
