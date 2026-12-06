package org.killze.acgbox.controller;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.killze.acgbox.config.JwtConfig;
import org.killze.acgbox.config.SecurityConfig;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.exception.GlobalExceptionHandler;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.killze.acgbox.vo.web.WebCollectionPageVO;
import org.killze.acgbox.vo.web.WebCollectionPrivateVO;
import org.killze.acgbox.vo.web.WebCollectionRowVO;
import org.killze.acgbox.vo.web.WebPublicProfileVO;
import org.killze.acgbox.web.controller.AccountCollectionsController;
import org.killze.acgbox.web.controller.PublicUserController;
import org.killze.acgbox.web.service.PublicUserService;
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

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 本人/公开个人主页接口的认证、隐私响应和请求校验测试。
 *
 * 使用真实 Spring Security 过滤链，服务层使用模拟对象，不连接数据库。
 */
@SpringJUnitWebConfig(PublicUserControllerTests.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "jwt.issuer=acgbox-admin",
        "jwt.audience=acgbox-admin",
        "jwt.web-audience=acgbox-web",
        "jwt.expiration=7200"
})
class PublicUserControllerTests {

    private static final String SELF = "/web/account/collections";
    private static final String PROFILE = "/web/users/2/profile";
    private static final String PUBLIC_COLLECTIONS = "/web/users/2/collections";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtEncoder jwtEncoder;

    @MockitoBean
    private PublicUserService publicUserService;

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
    void shouldRequireWebTokenForOwnCollections() throws Exception {
        mockMvc.perform(get(SELF)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(SELF).header(HttpHeaders.AUTHORIZATION, "Bearer " + managementToken()))
                .andExpect(status().isUnauthorized());

        when(publicUserService.ownCollections(1L, 1, null, null))
                .thenReturn(new WebCollectionPageVO(true, List.of(), 0, 1, 20, 0));
        mockMvc.perform(get(SELF).header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.visible").value(true))
                .andExpect(jsonPath("$.data.pageSize").value(20))
                .andExpect(header().string("Cache-Control", containsString("no-store")));

        verify(publicUserService).ownCollections(1L, 1, null, null);
    }

    @Test
    void shouldPassPageAndFiltersForOwnCollections() throws Exception {
        when(publicUserService.ownCollections(1L, 2, "ANIME", "DONE"))
                .thenReturn(new WebCollectionPageVO(true, List.of(), 21, 2, 20, 2));

        mockMvc.perform(get(SELF).param("page", "2").param("targetType", "ANIME").param("status", "DONE")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(2))
                .andExpect(jsonPath("$.data.total").value(21))
                .andExpect(jsonPath("$.data.totalPages").value(2));

        verify(publicUserService).ownCollections(1L, 2, "ANIME", "DONE");
    }

    @Test
    void shouldServePublicProfileAnonymouslyAndIgnoreBearerTokens() throws Exception {
        when(publicUserService.profile(2L))
                .thenReturn(new WebPublicProfileVO("box_0002", "昵称", "https://img.example.invalid/a.png", "简介"));

        mockMvc.perform(get(PROFILE))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.username").value("box_0002"))
                .andExpect(jsonPath("$.data.nickname").value("昵称"))
                .andExpect(jsonPath("$.data.avatarUrl").value("https://img.example.invalid/a.png"))
                .andExpect(jsonPath("$.data.bio").value("简介"))
                .andExpect(jsonPath("$.data.email").doesNotExist())
                .andExpect(jsonPath("$.data.maskedEmail").doesNotExist())
                .andExpect(jsonPath("$.data.role").doesNotExist())
                .andExpect(header().string("Cache-Control", containsString("no-store")));
        mockMvc.perform(get(PROFILE).header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk());
        mockMvc.perform(get(PROFILE).header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isOk());

        verify(publicUserService, times(3)).profile(2L);
    }

    @Test
    void shouldReturnOnlyVisibilityForPrivateCollections() throws Exception {
        when(publicUserService.publicCollections(2L, 1, null, null))
                .thenReturn(new WebCollectionPrivateVO(false));

        // 公开视角即使携带本人令牌也只返回 visible=false。
        mockMvc.perform(get(PUBLIC_COLLECTIONS).header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.visible").value(false))
                .andExpect(jsonPath("$.data.rows").doesNotExist())
                .andExpect(jsonPath("$.data.total").doesNotExist())
                .andExpect(jsonPath("$.data.page").doesNotExist())
                .andExpect(jsonPath("$.data.totalPages").doesNotExist())
                .andExpect(header().string("Cache-Control", containsString("no-store")));

        verify(publicUserService).publicCollections(2L, 1, null, null);
    }

    @Test
    void shouldRenderPublicCollectionRows() throws Exception {
        when(publicUserService.publicCollections(2L, 1, "BOOK", "WANT"))
                .thenReturn(new WebCollectionPageVO(true, List.of(
                        new WebCollectionRowVO("BOOK", 3L, "书籍三", null, "WANT", 8,
                                LocalDateTime.of(2026, 12, 1, 10, 0), true)), 1, 1, 20, 1));

        mockMvc.perform(get(PUBLIC_COLLECTIONS).param("targetType", "BOOK").param("status", "WANT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.visible").value(true))
                .andExpect(jsonPath("$.data.rows[0].targetType").value("BOOK"))
                .andExpect(jsonPath("$.data.rows[0].targetId").value(3))
                .andExpect(jsonPath("$.data.rows[0].name").value("书籍三"))
                .andExpect(jsonPath("$.data.rows[0].coverUrl").value(nullValue()))
                .andExpect(jsonPath("$.data.rows[0].status").value("WANT"))
                .andExpect(jsonPath("$.data.rows[0].rating").value(8))
                .andExpect(jsonPath("$.data.rows[0].available").value(true))
                .andExpect(jsonPath("$.data.totalPages").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "abc", "1.5", "-1"})
    void shouldRejectInvalidPage(String page) throws Exception {
        mockMvc.perform(get(SELF).param("page", page)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("page 必须为大于等于 1 的整数"));

        verifyNoInteractions(publicUserService);
    }

    @Test
    void shouldRejectInvalidUserIdInPublicPath() throws Exception {
        mockMvc.perform(get("/web/users/abc/profile"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("userId 必须为有效的用户 ID"));
        mockMvc.perform(get("/web/users/0/collections"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.message").value("userId 必须为有效的用户 ID"));

        verifyNoInteractions(publicUserService);
    }

    @Test
    void shouldReturnBusinessErrorForMissingUser() throws Exception {
        when(publicUserService.profile(2L)).thenThrow(new BusinessException("用户不存在或已被禁用"));

        mockMvc.perform(get(PROFILE))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("用户不存在或已被禁用"));
    }

    @Test
    void shouldNotExposeUnlistedPublicUserPaths() throws Exception {
        mockMvc.perform(get("/web/users/2/other")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/web/users/2/profile/extra")).andExpect(status().isUnauthorized());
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
    @Import({SecurityConfig.class, JwtConfig.class, AccountCollectionsController.class,
            PublicUserController.class, GlobalExceptionHandler.class})
    static class TestConfig {
    }
}
