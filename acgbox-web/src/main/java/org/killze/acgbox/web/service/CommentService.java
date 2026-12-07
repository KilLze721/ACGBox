package org.killze.acgbox.web.service;

import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.exception.WebAuthException;
import org.killze.acgbox.vo.web.AdminCommentVO;
import org.killze.acgbox.vo.web.CommentPageVO;
import org.killze.acgbox.vo.web.WebCommentVO;
import org.killze.acgbox.web.mapper.PublicCatalogMapper;
import org.killze.acgbox.web.mapper.WorkCommentMapper;
import org.killze.acgbox.web.mapper.WorkCommentMapper.AdminRow;
import org.killze.acgbox.web.mapper.WorkCommentMapper.PublicRow;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 公开站作品评论。
 *
 * 公开列表只读取当前公开作品的 VISIBLE 评论；发布按账号跨作品限流；
 * 作者删除为物理删除，管理员隐藏只改可见性。读取评论不访问 Redis。
 */
@Service
public class CommentService {

    /** 公开和管理端列表每页固定 20 条。 */
    public static final int PAGE_SIZE = 20;

    private static final String VISIBLE = "VISIBLE";
    private static final String HIDDEN = "HIDDEN";
    private static final int RATE_LIMIT_SECONDS = 10;
    private static final DefaultRedisScript<Long> LIMIT_SCRIPT = new DefaultRedisScript<>();

    static {
        LIMIT_SCRIPT.setLocation(new ClassPathResource("redis/comment/limit.lua"));
        LIMIT_SCRIPT.setResultType(Long.class);
    }

    private final PublicCatalogMapper catalogMapper;
    private final WorkCommentMapper commentMapper;
    private final StringRedisTemplate redis;

    public CommentService(PublicCatalogMapper catalogMapper, WorkCommentMapper commentMapper,
                          StringRedisTemplate redis) {
        this.catalogMapper = catalogMapper;
        this.commentMapper = commentMapper;
        this.redis = redis;
    }

    /** 公开评论分页；隐藏作品与不存在作品使用同一提示。 */
    public CommentPageVO<WebCommentVO> publicComments(CatalogTarget target, int page) {
        validatePage(page);
        requireVisible(target);
        long total = commentMapper.countPublic(target.type(), target.id());
        List<WebCommentVO> rows = commentMapper.selectPublicPage(target.type(), target.id(),
                        PAGE_SIZE, offset(page))
                .stream().map(this::webView).toList();
        return new CommentPageVO<>(rows, total, page, PAGE_SIZE, totalPages(total));
    }

    /**
     * 发布评论：先校验内容和作品公开，再按账号限流，最后写入。
     * 限流命中时抛出 429 业务异常，Redis 故障时不写入并返回服务错误。
     */
    @Transactional(rollbackFor = Exception.class)
    public WebCommentVO create(long authorId, CatalogTarget target, String content) {
        String normalized = normalizeContent(content);
        requireVisible(target);
        enforceRateLimit(authorId);
        Long id = commentMapper.insert(target.type(), target.id(), authorId, normalized);
        if (id == null) {
            throw new BusinessException("评论发布失败，请稍后重试");
        }
        PublicRow row = commentMapper.selectPublicById(id);
        if (row == null) {
            throw new BusinessException("评论发布失败，请稍后重试");
        }
        return webView(row);
    }

    /** 作者删除本人评论；删除条件同时包含评论 ID 和作者 ID，非作者不会影响记录。 */
    public void deleteOwn(long authorId, long commentId) {
        if (commentMapper.deleteOwn(commentId, authorId) == 0) {
            throw new BusinessException("评论不存在或无权删除");
        }
    }

    /** 管理端分页，默认只看可见评论；可按作品和可见性筛选。 */
    public CommentPageVO<AdminCommentVO> adminComments(int page, String targetType, Long targetId,
                                                       String visibility) {
        validatePage(page);
        String actualVisibility = visibility == null || visibility.isBlank() ? VISIBLE : visibility;
        if (!VISIBLE.equals(actualVisibility) && !HIDDEN.equals(actualVisibility)) {
            throw new BusinessException("visibility 必须为 VISIBLE 或 HIDDEN");
        }
        if (targetType != null && !targetType.isBlank()
                && !"ANIME".equals(targetType) && !"BOOK".equals(targetType)) {
            throw new BusinessException("targetType 必须为 ANIME 或 BOOK");
        }
        if (targetId != null && (targetId < 1 || targetId > Integer.MAX_VALUE)) {
            throw new BusinessException("targetId 必须为有效的作品 ID");
        }
        String actualType = targetType == null || targetType.isBlank() ? null : targetType;
        long total = commentMapper.countAdmin(actualType, targetId, actualVisibility);
        List<AdminCommentVO> rows = commentMapper.selectAdminPage(actualType, targetId, actualVisibility,
                        PAGE_SIZE, offset(page))
                .stream().map(this::adminView).toList();
        return new CommentPageVO<>(rows, total, page, PAGE_SIZE, totalPages(total));
    }

    /** 管理员隐藏评论；已隐藏时重复调用仍成功，记录不存在时报错。 */
    public void hide(long commentId) {
        if (commentMapper.hide(commentId) == 0) {
            throw new BusinessException("评论不存在");
        }
    }

    /** 去除两端空白，保留内部换行；按 Unicode 码点限制 1 到 500。 */
    private String normalizeContent(String content) {
        if (content == null) {
            throw new BusinessException("评论内容不能为空");
        }
        String value = content.strip();
        if (value.isEmpty()) {
            throw new BusinessException("评论内容不能为空");
        }
        if (value.codePointCount(0, value.length()) > 500) {
            throw new BusinessException("评论内容最多 500 个字符");
        }
        return value;
    }

    /** 同一账号跨作品 10 秒最多发布一次；读取评论不调用 Redis。 */
    private void enforceRateLimit(long authorId) {
        Long result;
        try {
            result = redis.execute(LIMIT_SCRIPT,
                    List.of("acgbox:web-comment:author:" + authorId),
                    Integer.toString(RATE_LIMIT_SECONDS));
        } catch (DataAccessException exception) {
            throw new BusinessException("评论服务暂不可用，请稍后重试");
        }
        if (result == null) {
            throw new BusinessException("评论服务暂不可用，请稍后重试");
        }
        if (result > 0) {
            throw WebAuthException.throttled(Math.max(1L, result));
        }
    }

    /** 与公开详情的可见性规则一致：作品存在且 work_visibility 未隐藏。 */
    private void requireVisible(CatalogTarget target) {
        if (catalogMapper.selectVisibleWorkId(target.anime(), target.id()) == null) {
            throw new BusinessException("作品不存在或未公开");
        }
    }

    private void validatePage(int page) {
        if (page < 1) {
            throw new BusinessException("page 必须为大于等于 1 的整数");
        }
    }

    private long offset(int page) {
        return (long) (page - 1) * PAGE_SIZE;
    }

    private int totalPages(long total) {
        return total == 0 ? 0 : (int) ((total + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    private WebCommentVO webView(PublicRow row) {
        return new WebCommentVO(row.id().toString(), row.authorId().toString(), row.username(),
                row.nickname(), row.avatarUrl(), row.content(), row.createdAt());
    }

    private AdminCommentVO adminView(AdminRow row) {
        return new AdminCommentVO(row.id().toString(), row.authorId().toString(), row.targetType(),
                row.targetId(), row.visibility(), row.username(), row.nickname(), row.avatarUrl(),
                row.content(), row.createdAt());
    }
}
