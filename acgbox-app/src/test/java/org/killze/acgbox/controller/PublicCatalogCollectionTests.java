package org.killze.acgbox.controller;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.killze.acgbox.config.JwtConfig;
import org.killze.acgbox.config.SecurityConfig;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.exception.GlobalExceptionHandler;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.killze.acgbox.vo.common.PageVO;
import org.killze.acgbox.vo.web.PublicCatalogVO.Anime;
import org.killze.acgbox.vo.web.PublicCatalogVO.Book;
import org.killze.acgbox.web.controller.PublicCatalogController;
import org.killze.acgbox.web.service.PublicCatalogService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 公开目录的匿名读、个人收藏筛选 JWT 要求和含个人信息响应缓存头测试。
 */
@SpringJUnitWebConfig(PublicCatalogCollectionTests.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "jwt.issuer=acgbox-admin",
        "jwt.audience=acgbox-admin",
        "jwt.web-audience=acgbox-web",
        "jwt.expiration=7200"
})
class PublicCatalogCollectionTests {

    private static final String ANIME_PAGE = "/web/anime/page";
    private static final String BOOK_PAGE = "/web/book/page";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtEncoder jwtEncoder;

    @MockitoBean
    private PublicCatalogService catalogService;

    @MockitoBean
    private UserAccountMapper userAccountMapper;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), UserAccount.class);
        UserAccount account = UserAccount.builder()
                .id(1L).username("box_0001").role("USER").enabled(true).tokenVersion(0L).build();
        when(userAccountMapper.selectOne(any())).thenReturn(account);
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void shouldAllowGuestCatalogWithAllFilter() throws Exception {
        when(catalogService.pageAnime(any(), isNull())).thenReturn(animePage(null, null));

        mockMvc.perform(get(ANIME_PAGE).param("collectionFilter", "ALL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.rows[0].average").value(8.3))
                .andExpect(jsonPath("$.data.rows[0].ratingCount").value(3))
                .andExpect(jsonPath("$.data.rows[0].myStatus").value(nullValue()))
                .andExpect(jsonPath("$.data.rows[0].myRating").value(nullValue()))
                .andExpect(header().string(HttpHeaders.VARY, containsString("Authorization")));

        verify(catalogService).pageAnime(any(), isNull());
    }

    @Test
    void shouldRequireWebTokenForPersonalCollectionFilter() throws Exception {
        mockMvc.perform(get(ANIME_PAGE).param("collectionFilter", "COLLECTED"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get(BOOK_PAGE).param("collectionFilter", "UNCOLLECTED")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managementToken()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get(ANIME_PAGE).param("collectionFilter", "COLLECTED")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());

        verify(catalogService, never()).pageAnime(any(), any());
        verify(catalogService, never()).pageBook(any(), any());
    }

    @Test
    void shouldReturnPersonalFieldsAndNoStoreForWebToken() throws Exception {
        when(catalogService.pageAnime(any(), any())).thenReturn(animePage("DONE", 8));
        when(catalogService.pageBook(any(), any())).thenReturn(bookPage());

        mockMvc.perform(get(ANIME_PAGE).param("collectionFilter", "COLLECTED")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rows[0].myStatus").value("DONE"))
                .andExpect(jsonPath("$.data.rows[0].myRating").value(8))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string(HttpHeaders.VARY, containsString("Authorization")));

        mockMvc.perform(get(BOOK_PAGE).param("collectionFilter", "ALL")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rows[0].myStatus").value("WANT"))
                .andExpect(jsonPath("$.data.rows[0].myRating").value(7))
                .andExpect(header().string("Cache-Control", containsString("no-store")));

        verify(catalogService).pageAnime(any(), any());
        verify(catalogService).pageBook(any(), any());
    }

    private PageVO<Anime> animePage(String myStatus, Integer myRating) {
        Anime row = new Anime(7L, "动画", List.of(), null, 1L, LocalDate.of(2026, 1, 1),
                null, null, List.of(), List.of(), List.of(), null,
                new BigDecimal("8.3"), 3L, myStatus, myRating);
        return PageVO.<Anime>builder().pageNum(1L).pageSize(20L).total(1L).pages(1L)
                .rows(List.of(row)).build();
    }

    private PageVO<Book> bookPage() {
        Book row = new Book(7L, "书籍", List.of(), null, 1L, LocalDate.of(2026, 1, 1),
                null, null, List.of(), List.of(), List.of(), null,
                null, 0L, "WANT", 7);
        return PageVO.<Book>builder().pageNum(1L).pageSize(20L).total(1L).pages(1L)
                .rows(List.of(row)).build();
    }

    private String webToken() {
        return token("USER", "1", "acgbox-web");
    }

    private String managementToken() {
        return token("ADMIN", "1", "acgbox-admin");
    }

    private String token(String role, String subject, String audience) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("acgbox-admin")
                .audience(List.of(audience))
                .subject(subject)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .claim("role", role)
                .claim("token_version", 0L)
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    @TestConfiguration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, JwtConfig.class, PublicCatalogController.class,
            GlobalExceptionHandler.class})
    static class TestConfig {
    }
}
