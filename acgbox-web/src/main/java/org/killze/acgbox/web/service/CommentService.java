package org.killze.acgbox.web.service;

import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.exception.WebAuthException;
import org.killze.acgbox.vo.web.AdminCommentVO;
import org.killze.acgbox.vo.web.CommentLikeVO;
import org.killze.acgbox.vo.web.CommentPageVO;
import org.killze.acgbox.vo.web.WebCommentVO;
import org.killze.acgbox.web.mapper.PublicCatalogMapper;
import org.killze.acgbox.web.mapper.WorkCommentMapper;
import org.killze.acgbox.web.mapper.WorkCommentMapper.AdminRow;
import org.killze.acgbox.web.mapper.WorkCommentMapper.LikeTargetRow;
import org.killze.acgbox.web.mapper.WorkCommentMapper.PublicRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 公开站作品评论。
 *
 * 公开列表只读取当前公开作品的 VISIBLE 评论；发布按账号跨作品限流；
 * 作者删除为物理删除，管理员隐藏只改可见性。游客读取不访问 Redis，登录后仅批量读取已赞状态。
 */
@Service
public class CommentService {

    private static final Logger log = LoggerFactory.getLogger(CommentService.class);

    /** 公开和管理端列表每页固定 20 条。 */
    public static final int PAGE_SIZE = 20;

    private static final String VISIBLE = "VISIBLE";
    private static final String HIDDEN = "HIDDEN";
    private static final int RATE_LIMIT_SECONDS = 10;
    private static final Duration LIKE_LOCK_TTL = Duration.ofSeconds(10);
    private static final int LIKE_LOCK_RETRIES = 5;
    private static final long LIKE_LOCK_RETRY_MILLIS = 30L;
    private static final long LIKE_PENDING_TTL_SECONDS = 300L;
    private static final DefaultRedisScript<Long> LIMIT_SCRIPT = new DefaultRedisScript<>();
    private static final DefaultRedisScript<Long> TOGGLE_LIKE_SCRIPT = new DefaultRedisScript<>();
    private static final DefaultRedisScript<Long> COMPENSATE_LIKE_SCRIPT = new DefaultRedisScript<>();
    private static final DefaultRedisScript<Long> FINISH_LIKE_SCRIPT = new DefaultRedisScript<>();
    private static final DefaultRedisScript<Long> RELEASE_LIKE_LOCK_SCRIPT = new DefaultRedisScript<>();

    static {
        LIMIT_SCRIPT.setLocation(new ClassPathResource("redis/comment/limit.lua"));
        LIMIT_SCRIPT.setResultType(Long.class);
        TOGGLE_LIKE_SCRIPT.setLocation(new ClassPathResource("redis/comment/toggle-like.lua"));
        TOGGLE_LIKE_SCRIPT.setResultType(Long.class);
        COMPENSATE_LIKE_SCRIPT.setLocation(new ClassPathResource("redis/comment/compensate-like.lua"));
        COMPENSATE_LIKE_SCRIPT.setResultType(Long.class);
        FINISH_LIKE_SCRIPT.setLocation(new ClassPathResource("redis/comment/finish-like.lua"));
        FINISH_LIKE_SCRIPT.setResultType(Long.class);
        RELEASE_LIKE_LOCK_SCRIPT.setLocation(new ClassPathResource("redis/comment/release-like-lock.lua"));
        RELEASE_LIKE_LOCK_SCRIPT.setResultType(Long.class);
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
        return publicComments(target, page, null);
    }

    /** 登录后按当前账号批量读取已赞状态；游客不访问 Redis，likedByMe 固定 false。 */
    public CommentPageVO<WebCommentVO> publicComments(CatalogTarget target, int page, Long viewerId) {
        validatePage(page);
        requireVisible(target);
        long total = commentMapper.countPublic(target.type(), target.id());
        List<PublicRow> records = commentMapper.selectPublicPage(target.type(), target.id(),
                PAGE_SIZE, offset(page));
        Map<Long, Boolean> liked = viewerId == null ? Map.of()
                : likedStates(records.stream().map(PublicRow::id).toList(), viewerId);
        List<WebCommentVO> rows = records.stream()
                .map(row -> webView(row, viewerId == null ? Boolean.FALSE : liked.get(row.id())))
                .toList();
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
        return webView(row, false);
    }

    /** 作者删除本人评论；删除条件同时包含评论 ID 和作者 ID，非作者不会影响记录。 */
    public void deleteOwn(long authorId, long commentId) {
        if (commentMapper.deleteOwn(commentId, authorId) == 0) {
            throw new BusinessException("评论不存在或无权删除");
        }
        // 评论删除后尽力清理点赞集合；Redis 故障不撤销已完成的数据库删除。
        try {
            redis.delete(likeSetKey(commentId));
        } catch (DataAccessException exception) {
            log.warn("评论删除后清理点赞集合失败: commentId={}", commentId);
        }
    }

    /**
     * 设置当前账号的点赞状态。
     *
     * Redis 集合负责账号级幂等，PostgreSQL 只保存总数。切换集合时一并写入待确认标记：
     * 若 Redis 命令超时后才执行，后续重试可根据标记补做一次数据库计数，避免“已赞但总数为 0”。
     */
    public CommentLikeVO setLike(long userId, long commentId, boolean liked) {
        String lockKey = likeLockKey(commentId, userId);
        String token = UUID.randomUUID().toString();
        acquireLikeLock(lockKey, token);
        try {
            LikeTargetRow target = commentMapper.selectLikeTarget(commentId);
            if (target == null) {
                throw new BusinessException("评论不存在或已隐藏");
            }
            requireVisible(CatalogTarget.of(target.targetType(), target.targetId()));
            for (int attempt = 0; attempt < 2; attempt++) {
                PendingLike pending = readPending(commentId, userId);
                if (pending != null) {
                    Integer resolved = resolvePending(commentId, userId, pending);
                    if (pending.liked() == liked) {
                        return new CommentLikeVO(resolved, liked);
                    }
                    // 上一次目标已结算，但当前请求方向不同，继续按当前请求切换。
                }
                String expected = token + "|" + (liked ? "1" : "0");
                Long changed;
                try {
                    changed = redis.execute(TOGGLE_LIKE_SCRIPT,
                            List.of(likeSetKey(commentId), likePendingKey(commentId, userId)),
                            Long.toString(userId), token, liked ? "1" : "0",
                            Long.toString(LIKE_PENDING_TTL_SECONDS));
                } catch (DataAccessException exception) {
                    throw likeUnavailable();
                }
                if (changed == null) {
                    throw likeUnavailable();
                }
                if (changed < 0) {
                    // 同一锁内理论上不会再出现标记；若出现则下一轮按标记结算。
                    continue;
                }
                if (changed == 0) {
                    return new CommentLikeVO(requireLikeCount(commentId), liked);
                }
                Integer current;
                try {
                    current = liked ? commentMapper.incrementLike(commentId)
                            : commentMapper.decrementLike(commentId);
                } catch (DataAccessException exception) {
                    compensateLike(commentId, userId, liked, expected);
                    throw likeUnavailable();
                }
                if (current == null) {
                    // 读取后、写入前评论被隐藏或删除。
                    compensateLike(commentId, userId, liked, expected);
                    throw new BusinessException("评论不存在或已隐藏");
                }
                finishPending(commentId, userId, expected);
                return new CommentLikeVO(current, liked);
            }
            throw likeUnavailable();
        } finally {
            releaseLikeLock(lockKey, token);
        }
    }

    /** 读取并结算上一次未确认的点赞目标；只有数据库成功后删除标记。 */
    private Integer resolvePending(long commentId, long userId, PendingLike pending) {
        Integer current;
        try {
            current = pending.liked() ? commentMapper.incrementLike(commentId)
                    : commentMapper.decrementLike(commentId);
        } catch (DataAccessException exception) {
            // 标记保留，恢复后重试可再次结算。
            throw likeUnavailable();
        }
        if (current == null) {
            finishPending(commentId, userId, pending.raw());
            throw new BusinessException("评论不存在或已隐藏");
        }
        finishPending(commentId, userId, pending.raw());
        return current;
    }

    /** 读取待确认标记；Redis 不可用时拒绝写入，避免再次产生未知状态。 */
    private PendingLike readPending(long commentId, long userId) {
        String raw;
        try {
            raw = redis.opsForValue().get(likePendingKey(commentId, userId));
        } catch (DataAccessException exception) {
            throw likeUnavailable();
        }
        if (raw == null) {
            return null;
        }
        int separator = raw.lastIndexOf('|');
        if (separator < 1 || separator == raw.length() - 1) {
            log.warn("评论点赞待确认标记格式无效: commentId={}", commentId);
            return null;
        }
        String state = raw.substring(separator + 1);
        if (!"0".equals(state) && !"1".equals(state)) {
            log.warn("评论点赞待确认状态无效: commentId={}", commentId);
            return null;
        }
        return new PendingLike("1".equals(state), raw);
    }

    /** 数据库成功后删除本次操作标记；失败时保留标记由 TTL 或下次重试兜底。 */
    private void finishPending(long commentId, long userId, String expected) {
        try {
            Long result = redis.execute(FINISH_LIKE_SCRIPT,
                    List.of(likePendingKey(commentId, userId)), expected);
            if (result == null || result == 0) {
                log.warn("评论点赞待确认标记未清除: commentId={}", commentId);
            }
        } catch (DataAccessException exception) {
            log.warn("评论点赞待确认标记清除失败: commentId={}", commentId);
        }
    }

    private Integer requireLikeCount(long commentId) {
        Integer current = commentMapper.selectLikeCount(commentId);
        if (current == null) {
            throw new BusinessException("评论不存在或已隐藏");
        }
        return current;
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

    private WebCommentVO webView(PublicRow row, Boolean likedByMe) {
        return new WebCommentVO(row.id().toString(), row.authorId().toString(), row.username(),
                row.nickname(), row.avatarUrl(), row.content(), row.createdAt(), row.likeCount(), likedByMe);
    }

    /** 登录用户一次 pipeline 查询当前页全部评论的已赞状态；Redis 故障时值为 null 表示未知。 */
    private Map<Long, Boolean> likedStates(List<Long> commentIds, long viewerId) {
        if (commentIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Boolean> result = new HashMap<>();
        try {
            byte[] member = Long.toString(viewerId).getBytes(StandardCharsets.UTF_8);
            List<Object> pipeline = redis.executePipelined((RedisCallback<Object>) connection -> {
                for (Long commentId : commentIds) {
                    connection.setCommands().sIsMember(
                            likeSetKey(commentId).getBytes(StandardCharsets.UTF_8), member);
                }
                return null;
            });
            for (int i = 0; i < commentIds.size(); i++) {
                Object value = pipeline != null && i < pipeline.size() ? pipeline.get(i) : null;
                result.put(commentIds.get(i), value instanceof Boolean bool ? bool : null);
            }
        } catch (RuntimeException exception) {
            log.warn("评论已赞状态批量读取失败，likedByMe 返回未知: count={}", commentIds.size());
            for (Long commentId : commentIds) {
                result.put(commentId, null);
            }
        }
        return result;
    }

    /** 先获取同账号同评论的短锁，使集合切换和数据库计数按操作顺序执行。 */
    private void acquireLikeLock(String lockKey, String token) {
        for (int attempt = 0; attempt < LIKE_LOCK_RETRIES; attempt++) {
            try {
                if (Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lockKey, token, LIKE_LOCK_TTL))) {
                    return;
                }
            } catch (DataAccessException exception) {
                throw likeUnavailable();
            }
            sleepQuietly();
        }
        throw new BusinessException("点赞操作正在处理中，请稍后重试");
    }

    /** 只释放本请求持有的锁，释放失败由锁 TTL 兜底。 */
    private void releaseLikeLock(String lockKey, String token) {
        try {
            redis.execute(RELEASE_LIKE_LOCK_SCRIPT, List.of(lockKey), token);
        } catch (DataAccessException exception) {
            log.warn("评论点赞锁释放失败，等待 TTL 兜底");
        }
    }

    /** 数据库写入失败时按待确认标记条件撤销集合变化，不撤销同一用户后续的新操作。 */
    private void compensateLike(long commentId, long userId, boolean liked, String expected) {
        try {
            redis.execute(COMPENSATE_LIKE_SCRIPT,
                    List.of(likeSetKey(commentId), likePendingKey(commentId, userId)),
                    Long.toString(userId), expected, liked ? "1" : "0");
        } catch (DataAccessException exception) {
            log.warn("评论点赞数据库失败后补偿集合失败: commentId={}", commentId);
        }
    }

    private BusinessException likeUnavailable() {
        return new BusinessException("点赞服务暂不可用，请稍后重试");
    }

    private void sleepQuietly() {
        try {
            Thread.sleep(LIKE_LOCK_RETRY_MILLIS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private String likeSetKey(long commentId) {
        return "acgbox:web-comment:likes:" + commentId;
    }

    private String likePendingKey(long commentId, long userId) {
        return "acgbox:web-comment:like-pending:" + commentId + ":" + userId;
    }

    private String likeLockKey(long commentId, long userId) {
        return "acgbox:web-comment:like-lock:" + commentId + ":" + userId;
    }

    /** 待确认标记：上一次集合切换已发生但数据库计数尚未确认。 */
    private record PendingLike(boolean liked, String raw) { }

    private AdminCommentVO adminView(AdminRow row) {
        return new AdminCommentVO(row.id().toString(), row.authorId().toString(), row.targetType(),
                row.targetId(), row.visibility(), row.username(), row.nickname(), row.avatarUrl(),
                row.content(), row.createdAt());
    }
}
