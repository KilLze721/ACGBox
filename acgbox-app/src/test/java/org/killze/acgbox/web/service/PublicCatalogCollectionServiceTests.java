package org.killze.acgbox.web.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.killze.acgbox.dto.web.PublicCatalogPageDTO;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.mapper.AliasMapper;
import org.killze.acgbox.mapper.TagMapper;
import org.killze.acgbox.mapper.TagRelationMapper;
import org.killze.acgbox.service.AdaptationTypeService;
import org.killze.acgbox.service.BookTypeService;
import org.killze.acgbox.service.BroadcastTypeService;
import org.killze.acgbox.vo.common.PageVO;
import org.killze.acgbox.vo.web.PublicCatalogVO.Anime;
import org.killze.acgbox.web.mapper.PublicCatalogMapper;
import org.killze.acgbox.web.mapper.PublicCatalogMapper.WorkRow;
import org.killze.acgbox.web.mapper.UserCollectionMapper;
import org.killze.acgbox.web.mapper.UserCollectionMapper.PageStateRow;
import org.killze.acgbox.web.mapper.UserCollectionMapper.RatingSummaryRow;
import org.killze.acgbox.web.service.impl.PublicCatalogServiceImpl;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 目录页收藏筛选参数、批量评分和批量本人状态的组装测试。
 */
class PublicCatalogCollectionServiceTests {

    private PublicCatalogMapper catalogMapper;
    private UserCollectionMapper collectionMapper;
    private RatingCacheService ratingCache;
    private PublicCatalogService service;
    private PublicCatalogPageDTO dto;

    @BeforeEach
    void setUp() {
        catalogMapper = mock(PublicCatalogMapper.class);
        collectionMapper = mock(UserCollectionMapper.class);
        ratingCache = mock(RatingCacheService.class);
        service = new PublicCatalogServiceImpl(catalogMapper, mock(AliasMapper.class),
                mock(TagRelationMapper.class), mock(TagMapper.class),
                mock(AdaptationTypeService.class), mock(BroadcastTypeService.class),
                mock(BookTypeService.class), collectionMapper, ratingCache, java.util.Optional.empty());
        dto = new PublicCatalogPageDTO();
        dto.setPageNum(1L);
        dto.setPageSize(20L);
        dto.setCollectionFilter("COLLECTED");

        Page<WorkRow> page = new Page<>(1, 20);
        page.setRecords(List.of(new WorkRow(7L, "动画", null, 1L, null,
                null, null, null, null, null, null, null, null, null, null, null, null)));
        page.setTotal(1L);
        when(catalogMapper.selectPage(any(), anyBoolean(), any(), any(), any(), any(), any())).thenReturn(page);
        when(catalogMapper.selectPersons(anyString(), anyList())).thenReturn(List.of());
        when(catalogMapper.selectCompanies(anyString(), anyList())).thenReturn(List.of());
        when(ratingCache.summaries("ANIME", List.of(7L))).thenReturn(Map.of(7L,
                new RatingSummaryRow(3, new BigDecimal("8.3"), 0, 0, 0, 0, 0, 0, 0, 2, 1, 0)));
        when(collectionMapper.selectPageStates(1L, "ANIME", List.of(7L)))
                .thenReturn(List.of(new PageStateRow(7L, "DONE", 8)));
    }

    @Test
    void shouldAttachBatchRatingsAndPersonalStateForLoggedInPage() {
        PageVO<Anime> result = service.pageAnime(dto, 1L);

        Anime row = result.getRows().getFirst();
        assertEquals(new BigDecimal("8.3"), row.average());
        assertEquals(3L, row.ratingCount());
        assertEquals("DONE", row.myStatus());
        assertEquals(8, row.myRating());
        assertEquals("COLLECTED", dto.getCollectionFilter());
        verify(ratingCache).summaries("ANIME", List.of(7L));
        verify(collectionMapper).selectPageStates(1L, "ANIME", List.of(7L));
        verify(catalogMapper).selectPage(any(), eq(true), any(), any(), any(), any(), eq(1L));
    }

    @Test
    void shouldKeepPersonalFieldsNullForGuestAndSkipPersonalQuery() {
        dto.setCollectionFilter("ALL");

        PageVO<Anime> result = service.pageAnime(dto);

        assertNull(result.getRows().getFirst().myStatus());
        assertNull(result.getRows().getFirst().myRating());
        assertEquals(new BigDecimal("8.3"), result.getRows().getFirst().average());
        verify(collectionMapper, never()).selectPageStates(anyLong(), anyString(), anyList());
        verify(catalogMapper).selectPage(any(), eq(true), any(), any(), any(), any(), isNull());
    }

    @Test
    void shouldRejectPersonalFilterWithoutAccount() {
        assertEquals("请先登录后使用收藏筛选",
                assertThrows(BusinessException.class, () -> service.pageAnime(dto, null)).getMessage());
    }

    @Test
    void shouldRejectUnknownCollectionFilter() {
        dto.setCollectionFilter("OWNED");

        assertEquals("collectionFilter 必须为 ALL、COLLECTED 或 UNCOLLECTED",
                assertThrows(BusinessException.class, () -> service.pageAnime(dto, 1L)).getMessage());
    }

    @Test
    void shouldTreatMissingFilterAsAll() {
        dto.setCollectionFilter(null);
        PageVO<Anime> result = service.pageAnime(dto, 1L);

        assertEquals("DONE", result.getRows().getFirst().myStatus());
        assertEquals("ALL", dto.getCollectionFilter());
    }
}
