package org.killze.acgbox.web.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.killze.acgbox.web.mapper.UserCollectionMapper;
import org.killze.acgbox.web.mapper.UserCollectionMapper.RatingSummaryRow;
import org.killze.acgbox.web.mapper.UserCollectionMapper.TargetRatingRow;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 社区评分缓存命中、冷页回填、零评分、版本 CAS 和 Redis 故障回退测试。
 * 使用模拟 Redis 和映射器，不连接外部服务。
 */
class RatingCacheServiceTests {

    private UserCollectionMapper collectionMapper;
    private StringRedisTemplate redis;
    private ValueOperations<String, String> values;
    private RatingCacheService service;

    @BeforeEach
    void setUp() {
        collectionMapper = mock(UserCollectionMapper.class);
        redis = mock(StringRedisTemplate.class);
        values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        service = new RatingCacheService(collectionMapper, redis);
    }

    @Test
    void shouldReadWholePageFromCacheInOneBatch() {
        String json = "{\"average\":8.3,\"ratingCount\":3,"
                + "\"distribution\":[0,0,0,0,0,0,0,2,1,0],\"version\":\"2\"}";
        when(values.multiGet(anyList())).thenReturn(Arrays.asList(json, null, "2", "2"));
        when(collectionMapper.selectRatingSummaries("ANIME", List.of(8L)))
                .thenReturn(List.of(new TargetRatingRow(8L, 0, null, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)));

        Map<Long, RatingSummaryRow> ratings = service.summaries("ANIME", List.of(7L, 8L));

        assertEquals(new BigDecimal("8.3"), ratings.get(7L).averageRating());
        assertEquals(3L, ratings.get(7L).ratingCount());
        assertEquals(0L, ratings.get(8L).ratingCount());
        assertNull(ratings.get(8L).averageRating());
        verify(collectionMapper).selectRatingSummaries("ANIME", List.of(8L));
        verify(collectionMapper, never()).selectRatingSummary(anyString(), anyLong());
    }

    @Test
    void shouldIgnoreCacheFromAnotherVersion() {
        String stale = "{\"average\":8.3,\"ratingCount\":3,"
                + "\"distribution\":[0,0,0,0,0,0,0,2,1,0],\"version\":\"1\"}";
        when(values.multiGet(anyList())).thenReturn(Arrays.asList(stale, "2"));
        when(collectionMapper.selectRatingSummaries("ANIME", List.of(7L)))
                .thenReturn(List.of(new TargetRatingRow(7L, 4, new BigDecimal("7.0"),
                        0, 0, 0, 0, 0, 0, 0, 0, 4, 0)));

        Map<Long, RatingSummaryRow> ratings = service.summaries("ANIME", List.of(7L));

        assertEquals(4L, ratings.get(7L).ratingCount());
        assertEquals(new BigDecimal("7.0"), ratings.get(7L).averageRating());
        verify(collectionMapper).selectRatingSummaries("ANIME", List.of(7L));
    }

    @Test
    void shouldFillZeroRatingIntoCache() {
        when(values.multiGet(anyList())).thenReturn(Arrays.asList(null, "0"));
        when(collectionMapper.selectRatingSummaries("ANIME", List.of(7L))).thenReturn(List.of());

        Map<Long, RatingSummaryRow> ratings = service.summaries("ANIME", List.of(7L));

        assertEquals(0L, ratings.get(7L).ratingCount());
        assertEquals(10, List.of(ratings.get(7L).score1(), ratings.get(7L).score2(),
                ratings.get(7L).score3(), ratings.get(7L).score4(), ratings.get(7L).score5(),
                ratings.get(7L).score6(), ratings.get(7L).score7(), ratings.get(7L).score8(),
                ratings.get(7L).score9(), ratings.get(7L).score10()).size());
        verify(values).multiGet(anyList());
    }

    @Test
    void shouldFallbackToGroupedQueryWhenBatchReadFails() {
        when(values.multiGet(anyList())).thenThrow(new DataAccessResourceFailureException("down"));
        when(collectionMapper.selectRatingSummaries("BOOK", List.of(7L, 8L)))
                .thenReturn(List.of(new TargetRatingRow(7L, 2, new BigDecimal("7.5"),
                        0, 0, 0, 0, 0, 0, 1, 0, 1, 0)));

        Map<Long, RatingSummaryRow> ratings = service.summaries("BOOK", List.of(7L, 8L));

        assertEquals(new BigDecimal("7.5"), ratings.get(7L).averageRating());
        assertEquals(2L, ratings.get(7L).ratingCount());
        assertEquals(0L, ratings.get(8L).ratingCount());
        verify(collectionMapper, times(1)).selectRatingSummaries("BOOK", List.of(7L, 8L));
    }

    @Test
    void shouldFallbackToDatabaseWhenDetailCacheReadFails() {
        when(values.get("acgbox:web-rating:cache:BOOK:8"))
                .thenThrow(new DataAccessResourceFailureException("down"));
        when(collectionMapper.selectRatingSummary("BOOK", 8))
                .thenReturn(new RatingSummaryRow(1, new BigDecimal("9.0"),
                        0, 0, 0, 0, 0, 0, 0, 0, 1, 0));

        RatingSummaryRow row = service.summary("BOOK", 8);

        assertEquals(new BigDecimal("9.0"), row.averageRating());
        assertEquals(1L, row.ratingCount());
    }

    @Test
    void shouldUseVersionCasBeforeWritingCache() {
        when(values.multiGet(anyList())).thenReturn(Arrays.asList(null, "3"));
        when(collectionMapper.selectRatingSummaries("ANIME", List.of(7L)))
                .thenReturn(List.of(new TargetRatingRow(7L, 1, new BigDecimal("8.0"),
                        0, 0, 0, 0, 0, 0, 0, 1, 0, 0)));
        when(redis.execute(any(), anyList(), anyString(), anyString(), anyString())).thenReturn(0L);

        Map<Long, RatingSummaryRow> ratings = service.summaries("ANIME", List.of(7L));

        assertEquals(new BigDecimal("8.0"), ratings.get(7L).averageRating());
        verify(redis).execute(any(), anyList(), eq("3"), anyString(), eq("300"));
    }

    @Test
    void shouldCaptureVersionBeforeGroupedQuery() {
        when(values.multiGet(anyList())).thenReturn(Arrays.asList(null, null));
        when(redis.execute(any(), anyList(), anyString())).thenReturn("0");
        when(collectionMapper.selectRatingSummaries("ANIME", List.of(7L)))
                .thenReturn(List.of(new TargetRatingRow(7L, 1, new BigDecimal("8.0"),
                        0, 0, 0, 0, 0, 0, 0, 1, 0, 0)));

        service.summaries("ANIME", List.of(7L));

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(redis, collectionMapper);
        order.verify(redis).execute(any(), anyList(), anyString());
        order.verify(collectionMapper).selectRatingSummaries("ANIME", List.of(7L));
    }

    @Test
    void shouldRetryInvalidationWithoutThrowing() {
        when(redis.execute(any(), anyList(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("down"));

        service.invalidate("ANIME", 7L);

        verify(redis, times(2)).execute(any(), anyList(), anyString());
    }

    @Test
    void shouldTreatCorruptCacheAsMiss() {
        when(values.multiGet(anyList())).thenReturn(Arrays.asList("{bad-json", "0"));
        when(collectionMapper.selectRatingSummaries("ANIME", List.of(7L)))
                .thenReturn(List.of(new TargetRatingRow(7L, 1, new BigDecimal("6.0"),
                        0, 0, 0, 0, 0, 1, 0, 0, 0, 0)));

        Map<Long, RatingSummaryRow> ratings = service.summaries("ANIME", List.of(7L));

        assertEquals(new BigDecimal("6.0"), ratings.get(7L).averageRating());
        verify(collectionMapper).selectRatingSummaries("ANIME", List.of(7L));
    }
}
