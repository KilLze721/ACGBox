package org.killze.acgbox.web.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.vo.web.WebCollectionVO;
import org.killze.acgbox.vo.web.WebRatingSummaryVO;
import org.killze.acgbox.web.mapper.PublicCatalogMapper;
import org.killze.acgbox.web.mapper.UserCollectionMapper;
import org.killze.acgbox.web.mapper.UserCollectionMapper.CollectionRow;
import org.killze.acgbox.web.mapper.UserCollectionMapper.RatingSummaryRow;
import org.killze.acgbox.web.service.impl.CollectionServiceImpl;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 收藏、评分与社区评分聚合的服务规则测试，不连接数据库。
 */
class CollectionServiceTests {

    private static final CatalogTarget ANIME_7 = CatalogTarget.of("ANIME", 7);

    private CollectionService service;
    private PublicCatalogMapper catalogMapper;
    private UserCollectionMapper collectionMapper;
    private RatingCacheService ratingCache;

    @BeforeEach
    void setUp() {
        catalogMapper = mock(PublicCatalogMapper.class);
        collectionMapper = mock(UserCollectionMapper.class);
        ratingCache = mock(RatingCacheService.class);
        service = new CollectionServiceImpl(catalogMapper, collectionMapper, ratingCache);
        when(catalogMapper.selectVisibleWorkId(true, 7)).thenReturn(7L);
    }

    @Test
    void shouldReturnNullsWhenNotCollected() {
        when(collectionMapper.select(1L, "ANIME", 7)).thenReturn(null);

        WebCollectionVO view = service.get(1L, ANIME_7);

        assertNull(view.status());
        assertNull(view.rating());
    }

    @Test
    void shouldReturnStoredStatusAndRating() {
        when(collectionMapper.select(1L, "ANIME", 7)).thenReturn(new CollectionRow("DONE", 8));

        WebCollectionVO view = service.get(1L, ANIME_7);

        assertEquals("DONE", view.status());
        assertEquals(8, view.rating());
    }

    @Test
    void shouldUpsertStatusAndKeepRating() {
        when(collectionMapper.select(1L, "ANIME", 7)).thenReturn(new CollectionRow("DOING", 8));

        WebCollectionVO view = service.saveStatus(1L, ANIME_7, "DOING");

        assertEquals("DOING", view.status());
        assertEquals(8, view.rating());
        verify(collectionMapper).upsertStatus(1L, "ANIME", 7, "DOING");
        verify(collectionMapper, never()).delete(anyLong(), anyString(), anyLong());
        verify(collectionMapper, never()).updateRating(anyLong(), anyString(), anyLong(), any());
    }

    @Test
    void shouldDeleteCollectionAndRatingWhenStatusIsNull() {
        when(collectionMapper.select(1L, "ANIME", 7)).thenReturn(new CollectionRow("DONE", 8));

        WebCollectionVO view = service.saveStatus(1L, ANIME_7, null);

        assertNull(view.status());
        assertNull(view.rating());
        verify(collectionMapper).delete(1L, "ANIME", 7);
        verify(collectionMapper, never()).upsertStatus(anyLong(), anyString(), anyLong(), anyString());
        verify(ratingCache).invalidate("ANIME", 7);
    }

    @Test
    void shouldNotInvalidateWhenDeletingCollectionWithoutRating() {
        when(collectionMapper.select(1L, "ANIME", 7)).thenReturn(new CollectionRow("WANT", null));

        service.saveStatus(1L, ANIME_7, null);

        verify(collectionMapper).delete(1L, "ANIME", 7);
        verify(ratingCache, never()).invalidate(anyString(), anyLong());
    }

    @Test
    void shouldUpdateExistingRatingWithoutCreatingCollection() {
        when(collectionMapper.select(1L, "ANIME", 7))
                .thenReturn(new CollectionRow("DONE", 8), new CollectionRow("DONE", 9));
        when(collectionMapper.updateRating(1L, "ANIME", 7, 9)).thenReturn(1);

        WebCollectionVO view = service.saveRating(1L, ANIME_7, 9);

        assertEquals("DONE", view.status());
        assertEquals(9, view.rating());
        verify(collectionMapper, never()).upsertStatus(anyLong(), anyString(), anyLong(), anyString());
        verify(ratingCache).invalidate("ANIME", 7);
    }

    @Test
    void shouldClearRatingAndKeepCollection() {
        when(collectionMapper.select(1L, "ANIME", 7))
                .thenReturn(new CollectionRow("DONE", 8), new CollectionRow("WANT", null));
        when(collectionMapper.updateRating(1L, "ANIME", 7, null)).thenReturn(1);

        WebCollectionVO view = service.saveRating(1L, ANIME_7, null);

        assertEquals("WANT", view.status());
        assertNull(view.rating());
        verify(ratingCache).invalidate("ANIME", 7);
    }

    @Test
    void shouldNotInvalidateWhenRatingIsUnchanged() {
        when(collectionMapper.select(1L, "ANIME", 7))
                .thenReturn(new CollectionRow("DONE", 8), new CollectionRow("DONE", 8));
        when(collectionMapper.updateRating(1L, "ANIME", 7, 8)).thenReturn(1);

        service.saveRating(1L, ANIME_7, 8);

        verify(ratingCache, never()).invalidate(anyString(), anyLong());
    }

    @Test
    void shouldRejectRatingWhenCollectionWasDeleted() {
        when(collectionMapper.updateRating(1L, "ANIME", 7, 9)).thenReturn(0);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.saveRating(1L, ANIME_7, 9));

        assertEquals("请先收藏作品后再评分", exception.getMessage());
        verify(collectionMapper).select(1L, "ANIME", 7);
        verify(collectionMapper, never()).upsertStatus(anyLong(), anyString(), anyLong(), anyString());
        verify(ratingCache, never()).invalidate(anyString(), anyLong());
    }

    @Test
    void shouldLockBeforeReadingOldRating() {
        when(collectionMapper.select(1L, "ANIME", 7))
                .thenReturn(new CollectionRow("DONE", 7), new CollectionRow("DONE", 8));
        when(collectionMapper.updateRating(1L, "ANIME", 7, 8)).thenReturn(1);

        service.saveRating(1L, ANIME_7, 8);

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(collectionMapper);
        order.verify(collectionMapper).lockCollection("1:ANIME:7");
        order.verify(collectionMapper).select(1L, "ANIME", 7);
        order.verify(collectionMapper).updateRating(1L, "ANIME", 7, 8);
    }

    @Test
    void shouldSaveStatusAndRatingInOneWrite() {
        when(collectionMapper.select(1L, "ANIME", 7))
                .thenReturn(new CollectionRow("WANT", 5), new CollectionRow("DONE", 8));

        WebCollectionVO view = service.save(1L, ANIME_7, "DONE", 8);

        assertEquals("DONE", view.status());
        assertEquals(8, view.rating());
        verify(collectionMapper).save(1L, "ANIME", 7, "DONE", 8);
        verify(collectionMapper, never()).upsertStatus(anyLong(), anyString(), anyLong(), anyString());
        verify(ratingCache).invalidate("ANIME", 7);
    }

    @Test
    void shouldClearRatingWhenSavingStatusWithoutRating() {
        when(collectionMapper.select(1L, "ANIME", 7)).thenReturn(new CollectionRow("DONE", 8));

        WebCollectionVO view = service.save(1L, ANIME_7, "DONE", null);

        assertEquals("DONE", view.status());
        assertNull(view.rating());
        verify(collectionMapper).save(1L, "ANIME", 7, "DONE", null);
        verify(ratingCache).invalidate("ANIME", 7);
    }

    @Test
    void shouldCancelOnlyWhenBothStatusAndRatingAreNull() {
        when(collectionMapper.select(1L, "ANIME", 7)).thenReturn(new CollectionRow("DONE", 8));

        WebCollectionVO view = service.save(1L, ANIME_7, null, null);

        assertNull(view.status());
        assertNull(view.rating());
        verify(collectionMapper).delete(1L, "ANIME", 7);
        verify(ratingCache).invalidate("ANIME", 7);
    }

    @Test
    void shouldRejectRatingWithoutStatusInSave() {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.save(1L, ANIME_7, null, 8));

        assertEquals("取消收藏时不能提交评分", exception.getMessage());
        verifyNoInteractions(collectionMapper, ratingCache);
    }

    @Test
    void shouldRejectHiddenOrMissingWorkBeforeTouchingCollection() {
        CatalogTarget missing = CatalogTarget.of("ANIME", 999);
        when(catalogMapper.selectVisibleWorkId(true, 999)).thenReturn(null);

        assertEquals("作品不存在或未公开",
                assertThrows(BusinessException.class, () -> service.get(1L, missing)).getMessage());
        assertEquals("作品不存在或未公开",
                assertThrows(BusinessException.class, () -> service.saveStatus(1L, missing, "WANT")).getMessage());
        assertEquals("作品不存在或未公开",
                assertThrows(BusinessException.class, () -> service.saveRating(1L, missing, 8)).getMessage());
        assertEquals("作品不存在或未公开",
                assertThrows(BusinessException.class, () -> service.ratingSummary(missing)).getMessage());
        verifyNoInteractions(collectionMapper, ratingCache);
    }

    @Test
    void shouldReturnEmptySummaryWithoutRatings() {
        when(ratingCache.summary("ANIME", 7))
                .thenReturn(new RatingSummaryRow(0, null, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0));

        WebRatingSummaryVO summary = service.ratingSummary(ANIME_7);

        assertNull(summary.average());
        assertEquals(0, summary.count());
        assertEquals(10, summary.distribution().size());
        assertTrue(summary.distribution().stream().allMatch(count -> count == 0L));
        verify(ratingCache).summary("ANIME", 7);
    }

    @Test
    void shouldReturnAggregatedAverageAndDistribution() {
        when(ratingCache.summary("ANIME", 7))
                .thenReturn(new RatingSummaryRow(3, new BigDecimal("8.3"),
                        0, 0, 0, 0, 0, 0, 0, 2, 1, 0));

        WebRatingSummaryVO summary = service.ratingSummary(ANIME_7);

        assertEquals(new BigDecimal("8.3"), summary.average());
        assertEquals(3, summary.count());
        assertEquals(List.of(0L, 0L, 0L, 0L, 0L, 0L, 0L, 2L, 1L, 0L), summary.distribution());
    }
}
