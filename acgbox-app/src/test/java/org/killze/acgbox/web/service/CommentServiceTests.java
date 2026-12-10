package org.killze.acgbox.web.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
import org.killze.acgbox.web.service.impl.CommentServiceImpl;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 评论服务的公开分页、内容校验、限流、作者删除和管理端筛选测试。
 * 使用模拟映射器和 Redis，不连接数据库。
 */
class CommentServiceTests {

    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 12, 7, 10, 0);
    private static final CatalogTarget ANIME_7 = CatalogTarget.of("ANIME", 7L);

    private PublicCatalogMapper catalogMapper;
    private WorkCommentMapper commentMapper;
    private StringRedisTemplate redis;
    private ValueOperations<String, String> likeValues;
    private SetOperations<String, String> likeSet;
    private CommentService service;

    @BeforeEach
    void setUp() {
        catalogMapper = mock(PublicCatalogMapper.class);
        commentMapper = mock(WorkCommentMapper.class);
        redis = mock(StringRedisTemplate.class);
        service = new CommentServiceImpl(catalogMapper, commentMapper, redis);
        when(catalogMapper.selectVisibleWorkId(anyBoolean(), anyLong())).thenReturn(1L);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenReturn(0L);
    }

    /** 点赞路径需要可用的短锁；单独启用，避免影响游客/隐藏作品不访问 Redis 的断言。 */
    @SuppressWarnings("unchecked")
    private void enableLikeLock() {
        likeValues = mock(ValueOperations.class);
        likeSet = mock(SetOperations.class);
        when(redis.opsForValue()).thenReturn(likeValues);
        when(redis.opsForSet()).thenReturn(likeSet);
        when(likeValues.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
    }

    @Test
    void shouldTrimEndsAndKeepInternalNewlines() {
        PublicRow row = new PublicRow(9L, 1L, "box_0001", "昵称", "/avatar.png",
                "第一行\n第二行", CREATED, 0);
        when(commentMapper.insert("ANIME", 7L, 1L, "第一行\n第二行")).thenReturn(9L);
        when(commentMapper.selectPublicById(9L)).thenReturn(row);

        WebCommentVO comment = service.create(1L, ANIME_7, "  第一行\n第二行 \n");

        assertEquals("9", comment.id());
        assertEquals("1", comment.authorId());
        assertEquals("第一行\n第二行", comment.content());
        verify(commentMapper).insert("ANIME", 7L, 1L, "第一行\n第二行");
    }

    @Test
    void shouldCountUnicodeCodePointsForLimit() {
        PublicRow row = new PublicRow(9L, 1L, "u", null, null, "字".repeat(500), CREATED, 0);
        when(commentMapper.insert("ANIME", 7L, 1L, "字".repeat(500))).thenReturn(9L);
        when(commentMapper.selectPublicById(9L)).thenReturn(row);

        assertEquals("字".repeat(500), service.create(1L, ANIME_7, "字".repeat(500)).content());

        BusinessException tooLong = assertThrows(BusinessException.class,
                () -> service.create(1L, ANIME_7, "😀".repeat(501)));
        assertEquals("评论内容最多 500 个字符", tooLong.getMessage());
    }

    @Test
    void shouldAcceptEmojiWithinCodePointLimit() {
        String content = "😀".repeat(250);
        PublicRow row = new PublicRow(9L, 1L, "u", null, null, content, CREATED, 0);
        when(commentMapper.insert("ANIME", 7L, 1L, content)).thenReturn(9L);
        when(commentMapper.selectPublicById(9L)).thenReturn(row);

        assertEquals(content, service.create(1L, ANIME_7, content).content());
    }

    @Test
    void shouldRejectBlankContent() {
        BusinessException blank = assertThrows(BusinessException.class,
                () -> service.create(1L, ANIME_7, " \n\t "));
        assertEquals("评论内容不能为空", blank.getMessage());

        BusinessException missing = assertThrows(BusinessException.class,
                () -> service.create(1L, ANIME_7, null));
        assertEquals("评论内容不能为空", missing.getMessage());
        verify(commentMapper, never()).insert(anyString(), anyLong(), anyLong(), anyString());
    }

    @Test
    void shouldRejectCommentOnHiddenWorkBeforeRedis() {
        when(catalogMapper.selectVisibleWorkId(false, 3L)).thenReturn(null);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.create(1L, CatalogTarget.of("BOOK", 3L), "内容"));

        assertEquals("作品不存在或未公开", error.getMessage());
        verifyNoInteractions(redis);
        verify(commentMapper, never()).insert(anyString(), anyLong(), anyLong(), anyString());
    }

    @Test
    void shouldRateLimitAccountAcrossDifferentWorks() {
        when(catalogMapper.selectVisibleWorkId(false, 8L)).thenReturn(8L);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenReturn(7L);

        WebAuthException error = assertThrows(WebAuthException.class,
                () -> service.create(1L, CatalogTarget.of("BOOK", 8L), "内容"));

        assertEquals(429, error.getCode());
        assertEquals(7L, error.getRetryAfterSeconds());
        verify(commentMapper, never()).insert(anyString(), anyLong(), anyLong(), anyString());
    }

    @Test
    void shouldRejectSecondSubmitWithinRateLimitWindow() {
        PublicRow row = new PublicRow(9L, 1L, "box_0001", null, null, "内容", CREATED, 0);
        when(commentMapper.insert("ANIME", 7L, 1L, "内容")).thenReturn(9L);
        when(commentMapper.selectPublicById(9L)).thenReturn(row);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenReturn(0L, 6L);

        service.create(1L, ANIME_7, "内容");
        WebAuthException error = assertThrows(WebAuthException.class,
                () -> service.create(1L, CatalogTarget.of("BOOK", 8L), "另一部作品"));

        assertEquals(429, error.getCode());
        assertEquals(6L, error.getRetryAfterSeconds());
        verify(commentMapper, times(1)).insert("ANIME", 7L, 1L, "内容");
    }

    @Test
    void shouldFailClosedWhenRateLimitRedisUnavailable() {
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("offline"));

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.create(1L, ANIME_7, "内容"));

        assertEquals("评论服务暂不可用，请稍后重试", error.getMessage());
        verify(commentMapper, never()).insert(anyString(), anyLong(), anyLong(), anyString());
    }

    @Test
    void shouldMapPublicPageWithFixedSizeAndOffset() {
        PublicRow row = new PublicRow(9007199254740993L, 9007199254740995L, "box_0001", "昵称",
                "/a.png", "内容", CREATED, 0);
        when(commentMapper.countPublic("ANIME", 7L)).thenReturn(21L);
        when(commentMapper.selectPublicPage("ANIME", 7L, 20, 0L)).thenReturn(List.of(row));

        CommentPageVO<WebCommentVO> page = service.publicComments(ANIME_7, 1);

        assertEquals(1, page.rows().size());
        assertEquals("9007199254740993", page.rows().getFirst().id());
        assertEquals("9007199254740995", page.rows().getFirst().authorId());
        assertEquals(21L, page.total());
        assertEquals(20, page.pageSize());
        assertEquals(2, page.totalPages());
        verify(commentMapper).selectPublicPage("ANIME", 7L, 20, 0L);
        verifyNoInteractions(redis);
    }

    @Test
    void shouldUseTwentyItemOffsetOnSecondPage() {
        when(commentMapper.countPublic("BOOK", 3L)).thenReturn(0L);
        when(commentMapper.selectPublicPage("BOOK", 3L, 20, 20L)).thenReturn(List.of());

        CommentPageVO<WebCommentVO> page = service.publicComments(CatalogTarget.of("BOOK", 3L), 2);

        assertEquals(2, page.page());
        assertEquals(0, page.totalPages());
        verify(commentMapper).selectPublicPage("BOOK", 3L, 20, 20L);
    }

    @Test
    void shouldRejectInvalidPage() {
        BusinessException error = assertThrows(BusinessException.class,
                () -> service.publicComments(ANIME_7, 0));
        assertEquals("page 必须为大于等于 1 的整数", error.getMessage());
    }

    @Test
    void shouldDeleteOnlyWithAuthorCondition() {
        when(commentMapper.deleteOwn(5L, 1L)).thenReturn(1);
        service.deleteOwn(1L, 5L);
        verify(commentMapper).deleteOwn(5L, 1L);

        when(commentMapper.deleteOwn(6L, 1L)).thenReturn(0);
        BusinessException error = assertThrows(BusinessException.class,
                () -> service.deleteOwn(1L, 6L));
        assertEquals("评论不存在或无权删除", error.getMessage());
    }

    @Test
    void shouldMapAdminPageAndDefaultToVisible() {
        AdminRow row = new AdminRow(9007199254740993L, 1L, "ANIME", 7L, "VISIBLE",
                "box_0001", null, null, "内容", CREATED);
        when(commentMapper.countAdmin(null, null, "VISIBLE")).thenReturn(1L);
        when(commentMapper.selectAdminPage(null, null, "VISIBLE", 20, 0L)).thenReturn(List.of(row));

        CommentPageVO<AdminCommentVO> page = service.adminComments(1, null, null, null);

        assertEquals("9007199254740993", page.rows().getFirst().id());
        assertEquals("ANIME", page.rows().getFirst().targetType());
        assertEquals(7L, page.rows().getFirst().targetId());
        assertEquals("VISIBLE", page.rows().getFirst().visibility());
        assertEquals(1, page.totalPages());
        verify(commentMapper).countAdmin(null, null, "VISIBLE");
    }

    @Test
    void shouldFilterAdminPageByTypeTargetAndHiddenVisibility() {
        when(commentMapper.countAdmin("BOOK", 3L, "HIDDEN")).thenReturn(0L);
        when(commentMapper.selectAdminPage("BOOK", 3L, "HIDDEN", 20, 20L)).thenReturn(List.of());

        service.adminComments(2, "BOOK", 3L, "HIDDEN");

        verify(commentMapper).countAdmin("BOOK", 3L, "HIDDEN");
        verify(commentMapper).selectAdminPage("BOOK", 3L, "HIDDEN", 20, 20L);
    }

    @Test
    void shouldRejectInvalidAdminFilters() {
        assertTrue(assertThrows(BusinessException.class,
                () -> service.adminComments(1, null, null, "ALL")).getMessage()
                .contains("visibility"));
        assertEquals("targetType 必须为 ANIME 或 BOOK",
                assertThrows(BusinessException.class,
                        () -> service.adminComments(1, "MANGA", null, null)).getMessage());
        assertEquals("targetId 必须为有效的作品 ID",
                assertThrows(BusinessException.class,
                        () -> service.adminComments(1, null, 0L, null)).getMessage());
    }

    @Test
    void shouldLikeIdempotentlyWithDatabaseCount() {
        enableLikeLock();
        when(commentMapper.selectLikeTarget(9L)).thenReturn(new LikeTargetRow("ANIME", 7L));
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(),
                anyString(), anyString(), anyString(), anyString())).thenReturn(1L, 0L);
        when(commentMapper.incrementLike(9L)).thenReturn(3);
        when(commentMapper.selectLikeCount(9L)).thenReturn(3);

        CommentLikeVO first = service.setLike(1L, 9L, true);
        CommentLikeVO duplicate = service.setLike(1L, 9L, true);

        assertEquals(3, first.likeCount());
        assertTrue(first.likedByMe());
        assertEquals(3, duplicate.likeCount());
        assertTrue(duplicate.likedByMe());
        verify(commentMapper, times(1)).incrementLike(9L);
        verify(commentMapper).selectLikeCount(9L);
    }

    @Test
    void shouldUnlikeAndFloorCountAtZero() {
        enableLikeLock();
        when(commentMapper.selectLikeTarget(9L)).thenReturn(new LikeTargetRow("ANIME", 7L));
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(),
                anyString(), anyString(), anyString(), anyString())).thenReturn(1L);
        when(commentMapper.decrementLike(9L)).thenReturn(0);

        CommentLikeVO result = service.setLike(1L, 9L, false);

        assertEquals(0, result.likeCount());
        assertEquals(false, result.likedByMe());
        verify(commentMapper).decrementLike(9L);
    }

    @Test
    void shouldCompensateWhenDatabaseWriteFails() {
        enableLikeLock();
        when(commentMapper.selectLikeTarget(9L)).thenReturn(new LikeTargetRow("ANIME", 7L));
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(),
                anyString(), anyString(), anyString(), anyString())).thenReturn(1L);
        when(commentMapper.incrementLike(9L)).thenThrow(new DataAccessResourceFailureException("offline"));

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.setLike(1L, 9L, true));

        assertEquals("点赞服务暂不可用，请稍后重试", error.getMessage());
        verify(redis).execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(),
                anyList(), anyString(), anyString(), anyString(), anyString());
        verify(redis).execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(),
                anyList(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldRejectLikeWhenCommentHidden() {
        enableLikeLock();
        when(commentMapper.selectLikeTarget(9L)).thenReturn(null);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.setLike(1L, 9L, true));

        assertEquals("评论不存在或已隐藏", error.getMessage());
        verify(commentMapper, never()).incrementLike(anyLong());
    }

    @Test
    void shouldRejectLikeWhenWorkHidden() {
        enableLikeLock();
        when(commentMapper.selectLikeTarget(9L)).thenReturn(new LikeTargetRow("ANIME", 8L));
        when(catalogMapper.selectVisibleWorkId(true, 8L)).thenReturn(null);

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.setLike(1L, 9L, true));

        assertEquals("作品不存在或未公开", error.getMessage());
        verify(commentMapper, never()).incrementLike(anyLong());
    }

    @Test
    void shouldRejectLikeWhenRedisLockUnavailable() {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new DataAccessResourceFailureException("offline"));

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.setLike(1L, 9L, true));

        assertEquals("点赞服务暂不可用，请稍后重试", error.getMessage());
        verifyNoInteractions(commentMapper);
    }

    @Test
    void shouldResolvePendingLikeWithoutTogglingAgain() {
        enableLikeLock();
        when(commentMapper.selectLikeTarget(9L)).thenReturn(new LikeTargetRow("ANIME", 7L));
        when(likeValues.get(anyString())).thenReturn("old-token|1");
        when(commentMapper.incrementLike(9L)).thenReturn(1);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenReturn(1L);

        CommentLikeVO result = service.setLike(1L, 9L, true);

        assertEquals(1, result.likeCount());
        assertTrue(result.likedByMe());
        verify(commentMapper).incrementLike(9L);
        verify(redis, never()).execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(),
                anyList(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldResolvePendingUnlikeWithoutTogglingAgain() {
        enableLikeLock();
        when(commentMapper.selectLikeTarget(9L)).thenReturn(new LikeTargetRow("ANIME", 7L));
        when(likeValues.get(anyString())).thenReturn("old-token|0");
        when(commentMapper.decrementLike(9L)).thenReturn(0);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenReturn(1L);

        CommentLikeVO result = service.setLike(1L, 9L, false);

        assertEquals(0, result.likeCount());
        assertEquals(false, result.likedByMe());
        verify(commentMapper).decrementLike(9L);
        verify(redis, never()).execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(),
                anyList(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldNotIncrementAgainWhenDoneMarkerRemains() {
        enableLikeLock();
        when(commentMapper.selectLikeTarget(9L)).thenReturn(new LikeTargetRow("ANIME", 7L));
        when(likeValues.get(anyString())).thenReturn("DONE|old-token|1");
        when(likeSet.isMember(anyString(), anyString())).thenReturn(true);
        when(commentMapper.selectLikeCount(9L)).thenReturn(1);

        CommentLikeVO result = service.setLike(1L, 9L, true);

        assertEquals(1, result.likeCount());
        assertTrue(result.likedByMe());
        verify(commentMapper, never()).incrementLike(anyLong());
        verify(redis, never()).execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(),
                anyList(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldReLikeAfterSetLossEvenWhenDoneMarkerRemains() {
        enableLikeLock();
        when(commentMapper.selectLikeTarget(9L)).thenReturn(new LikeTargetRow("ANIME", 7L));
        when(likeValues.get(anyString())).thenReturn("DONE|old-token|1");
        when(likeSet.isMember(anyString(), anyString())).thenReturn(false);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(),
                anyString(), anyString(), anyString(), anyString())).thenReturn(1L);
        when(commentMapper.incrementLike(9L)).thenReturn(2);

        CommentLikeVO result = service.setLike(1L, 9L, true);

        assertEquals(2, result.likeCount());
        assertTrue(result.likedByMe());
        verify(commentMapper).incrementLike(9L);
    }

    @Test
    void shouldHideCommentAndRejectMissingOne() {
        when(commentMapper.hide(5L)).thenReturn(1);
        service.hide(5L);
        verify(commentMapper).hide(5L);

        when(commentMapper.hide(6L)).thenReturn(0);
        assertEquals("评论不存在",
                assertThrows(BusinessException.class, () -> service.hide(6L)).getMessage());
    }
}
