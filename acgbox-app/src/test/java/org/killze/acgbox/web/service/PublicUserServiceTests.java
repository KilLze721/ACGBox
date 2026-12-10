package org.killze.acgbox.web.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.vo.web.WebCollectionPageVO;
import org.killze.acgbox.vo.web.WebCollectionPrivateVO;
import org.killze.acgbox.vo.web.WebCollectionRowVO;
import org.killze.acgbox.vo.web.WebPublicProfileVO;
import org.killze.acgbox.web.mapper.PublicUserMapper;
import org.killze.acgbox.web.mapper.PublicUserMapper.CollectionListRow;
import org.killze.acgbox.web.mapper.PublicUserMapper.ProfileRow;
import org.killze.acgbox.web.service.impl.PublicUserServiceImpl;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 公开主页与收藏列表的服务规则测试，不连接数据库。
 */
class PublicUserServiceTests {

    private PublicUserMapper mapper;
    private PublicUserService service;

    @BeforeEach
    void setUp() {
        mapper = mock(PublicUserMapper.class);
        service = new PublicUserServiceImpl(mapper);
    }

    @Test
    void shouldReturnOnlyWhitelistedProfileFields() {
        when(mapper.selectProfile(2L)).thenReturn(new ProfileRow("box_0002", "昵称", "https://img.example.invalid/a.png", "简介"));

        WebPublicProfileVO profile = service.profile(2L);

        assertEquals("box_0002", profile.username());
        assertEquals("昵称", profile.nickname());
        assertEquals("https://img.example.invalid/a.png", profile.avatarUrl());
        assertEquals("简介", profile.bio());
    }

    @Test
    void shouldReturnEmptyProfileFieldsWithoutProfileRow() {
        when(mapper.selectProfile(2L)).thenReturn(new ProfileRow("box_0002", null, null, null));

        WebPublicProfileVO profile = service.profile(2L);

        assertEquals("box_0002", profile.username());
        assertNull(profile.nickname());
        assertNull(profile.avatarUrl());
        assertNull(profile.bio());
    }

    @Test
    void shouldRejectMissingOrDisabledAccount() {
        when(mapper.selectProfile(99L)).thenReturn(null);

        assertEquals("用户不存在或已被禁用",
                assertThrows(BusinessException.class, () -> service.profile(99L)).getMessage());
    }

    @Test
    void shouldPageOwnCollectionsAndKeepUnavailableRows() {
        when(mapper.countCollections(1L, null, null, false)).thenReturn(21L);
        when(mapper.selectCollections(1L, null, null, false, 20, 0)).thenReturn(List.of(
                new CollectionListRow("ANIME", 7L, "动画七", "https://img.example.invalid/7.png",
                        "DONE", 8, LocalDateTime.of(2026, 12, 1, 10, 0), true),
                new CollectionListRow("BOOK", 9L, null, null, "WANT", null,
                        LocalDateTime.of(2026, 12, 1, 9, 0), false)));

        WebCollectionPageVO page = assertInstanceOf(WebCollectionPageVO.class,
                service.ownCollections(1L, 1, null, null));

        assertTrue(page.visible());
        assertEquals(21L, page.total());
        assertEquals(1, page.page());
        assertEquals(20, page.pageSize());
        assertEquals(2, page.totalPages());
        assertEquals(2, page.rows().size());
        WebCollectionRowVO hidden = page.rows().get(1);
        assertFalse(hidden.available());
        assertNull(hidden.name());
        assertNull(hidden.coverUrl());
        verify(mapper).countCollections(1L, null, null, false);
        verify(mapper).selectCollections(1L, null, null, false, 20, 0);
    }

    @Test
    void shouldUseSecondPageOffsetAndPassFilters() {
        when(mapper.countCollections(1L, "ANIME", "DONE", false)).thenReturn(25L);
        when(mapper.selectCollections(1L, "ANIME", "DONE", false, 20, 20)).thenReturn(List.of());

        WebCollectionPageVO page = assertInstanceOf(WebCollectionPageVO.class,
                service.ownCollections(1L, 2, "ANIME", "DONE"));

        assertEquals(2, page.page());
        assertEquals(2, page.totalPages());
        assertTrue(page.rows().isEmpty());
        verify(mapper).selectCollections(1L, "ANIME", "DONE", false, 20, 20);
    }

    @Test
    void shouldReturnOnlyVisibilityWhenCollectionIsPrivate() {
        when(mapper.selectProfile(1L)).thenReturn(new ProfileRow("box_0001", null, null, null));
        when(mapper.selectCollectionPublic(1L)).thenReturn(false);

        WebCollectionPrivateVO view = assertInstanceOf(WebCollectionPrivateVO.class,
                service.publicCollections(1L, 1, null, null));

        assertFalse(view.visible());
        verify(mapper, never()).countCollections(anyLong(), any(), any(), anyBoolean());
        verify(mapper, never()).selectCollections(anyLong(), any(), any(), anyBoolean(), anyInt(), anyLong());
    }

    @Test
    void shouldTreatMissingVisibilityRowAsPrivate() {
        when(mapper.selectProfile(1L)).thenReturn(new ProfileRow("box_0001", null, null, null));
        when(mapper.selectCollectionPublic(1L)).thenReturn(null);

        assertInstanceOf(WebCollectionPrivateVO.class, service.publicCollections(1L, 1, null, null));
        verify(mapper, never()).countCollections(anyLong(), any(), any(), anyBoolean());
    }

    @Test
    void shouldListOnlyPublicWorksWhenCollectionIsPublic() {
        when(mapper.selectProfile(1L)).thenReturn(new ProfileRow("box_0001", null, null, null));
        when(mapper.selectCollectionPublic(1L)).thenReturn(true);
        when(mapper.countCollections(1L, "BOOK", "WANT", true)).thenReturn(1L);
        when(mapper.selectCollections(1L, "BOOK", "WANT", true, 20, 0)).thenReturn(List.of(
                new CollectionListRow("BOOK", 3L, "书籍三", null, "WANT", 5,
                        LocalDateTime.of(2026, 12, 2, 10, 0), true)));

        WebCollectionPageVO page = assertInstanceOf(WebCollectionPageVO.class,
                service.publicCollections(1L, 1, "BOOK", "WANT"));

        assertEquals(1L, page.total());
        assertEquals(1, page.rows().size());
        assertEquals("BOOK", page.rows().getFirst().targetType());
        verify(mapper).countCollections(1L, "BOOK", "WANT", true);
        verify(mapper).selectCollections(1L, "BOOK", "WANT", true, 20, 0);
    }

    @Test
    void shouldRejectPublicCollectionsForMissingAccount() {
        when(mapper.selectProfile(99L)).thenReturn(null);

        assertEquals("用户不存在或已被禁用",
                assertThrows(BusinessException.class, () -> service.publicCollections(99L, 1, null, null)).getMessage());
        verify(mapper, never()).selectCollectionPublic(anyLong());
        verify(mapper, never()).countCollections(anyLong(), any(), any(), anyBoolean());
    }

    @Test
    void shouldValidatePageAndFiltersBeforeReadingData() {
        assertEquals("page 必须为大于等于 1 的整数",
                assertThrows(BusinessException.class, () -> service.ownCollections(1L, 0, null, null)).getMessage());
        assertEquals("targetType 必须为 ANIME 或 BOOK",
                assertThrows(BusinessException.class, () -> service.ownCollections(1L, 1, "anime", null)).getMessage());
        assertEquals("status 必须为 WANT、DOING、DONE、ON_HOLD 或 DROPPED",
                assertThrows(BusinessException.class, () -> service.ownCollections(1L, 1, null, "WATCH")).getMessage());
        assertEquals("targetType 必须为 ANIME 或 BOOK",
                assertThrows(BusinessException.class, () -> service.publicCollections(1L, 1, "MUSIC", null)).getMessage());
        verifyNoInteractions(mapper);
    }
}
