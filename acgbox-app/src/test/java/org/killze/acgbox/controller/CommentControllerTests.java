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
import org.killze.acgbox.exception.GlobalExceptionHandler;
import org.killze.acgbox.exception.WebAuthException;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.killze.acgbox.vo.web.AdminCommentVO;
import org.killze.acgbox.vo.web.CommentLikeVO;
import org.killze.acgbox.vo.web.CommentPageVO;
import org.killze.acgbox.vo.web.WebCommentVO;
import org.killze.acgbox.web.controller.AccountCommentController;
import org.killze.acgbox.web.controller.AdminCommentController;
import org.killze.acgbox.web.controller.PublicCommentController;
import org.killze.acgbox.web.service.CatalogTarget;
import org.killze.acgbox.web.service.CommentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 评论接口的公开读、公开站写、管理员审核权限、429 约定和参数校验测试。
 */
@SpringJUnitWebConfig(CommentControllerTests.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "jwt.issuer=acgbox-admin",
        "jwt.audience=acgbox-admin",
        "jwt.web-audience=acgbox-web",
        "jwt.expiration=7200"
})
class CommentControllerTests {

    private static final String PUBLIC = "/web/catalog/comments";
    private static final String ACCOUNT = "/web/account/comments";
    private static final String ADMIN = "/admin/comments";
    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 12, 7, 10, 0);

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtEncoder jwtEncoder;

    @MockitoBean
    private CommentService commentService;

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
    void shouldReadPublicCommentsWithOptionalWebToken() throws Exception {
        WebCommentVO row = new WebCommentVO("9007199254740993", "1", "box_0001", "昵称",
                "/avatar.png", "内容", CREATED, 7, false);
        when(commentService.publicComments(CatalogTarget.of("ANIME", 7L), 1, null))
                .thenReturn(new CommentPageVO<>(List.of(row), 21L, 1, 20, 2));
        when(commentService.publicComments(CatalogTarget.of("ANIME", 7L), 1, 1L))
                .thenReturn(new CommentPageVO<>(List.of(row), 21L, 1, 20, 2));

        mockMvc.perform(get(PUBLIC).param("targetType", "ANIME").param("targetId", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.rows[0].id").value("9007199254740993"))
                .andExpect(jsonPath("$.data.rows[0].authorId").value("1"))
                .andExpect(jsonPath("$.data.rows[0].nickname").value("昵称"))
                .andExpect(jsonPath("$.data.rows[0].likeCount").value(7))
                .andExpect(jsonPath("$.data.rows[0].likedByMe").value(false))
                .andExpect(jsonPath("$.data.rows[0].email").doesNotExist())
                .andExpect(jsonPath("$.data.rows[0].role").doesNotExist())
                .andExpect(jsonPath("$.data.total").value(21))
                .andExpect(jsonPath("$.data.pageSize").value(20))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(header().string(HttpHeaders.VARY, containsString("Authorization")));

        mockMvc.perform(get(PUBLIC).param("targetType", "ANIME").param("targetId", "7")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk());
        mockMvc.perform(get(PUBLIC).param("targetType", "ANIME").param("targetId", "7")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());

        verify(commentService).publicComments(CatalogTarget.of("ANIME", 7L), 1, null);
        verify(commentService).publicComments(CatalogTarget.of("ANIME", 7L), 1, 1L);
    }

    @Test
    void shouldRejectInvalidPublicTarget() throws Exception {
        mockMvc.perform(get(PUBLIC).param("targetType", "MANGA").param("targetId", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("targetType 必须为 ANIME 或 BOOK"));

        mockMvc.perform(get(PUBLIC).param("targetType", "ANIME").param("targetId", "7.5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500));

        verifyNoInteractions(commentService);
    }

    @Test
    void shouldRequireWebTokenToCreateAndDelete() throws Exception {
        mockMvc.perform(post(ACCOUNT).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"content\":\"内容\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(ACCOUNT).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"content\":\"内容\"}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managementToken()))
                .andExpect(status().isUnauthorized());

        WebCommentVO row = new WebCommentVO("9", "1", "box_0001", null, null, "内容", CREATED, 0, false);
        when(commentService.create(eq(1L), eq(CatalogTarget.of("ANIME", 7L)), any()))
                .thenReturn(row);
        mockMvc.perform(post(ACCOUNT).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"content\":\"  第一行\\n第二行 \"}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value("9"))
                .andExpect(jsonPath("$.data.content").value("内容"));
        verify(commentService).create(1L, CatalogTarget.of("ANIME", 7L), "  第一行\n第二行 ");

        mockMvc.perform(delete(ACCOUNT + "/55")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete(ACCOUNT + "/55")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(commentService).deleteOwn(1L, 55L);
    }

    @Test
    void shouldLikeAndUnlikeWithWebToken() throws Exception {
        mockMvc.perform(put(ACCOUNT + "/9/like").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"liked\":true}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put(ACCOUNT + "/9/like").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"liked\":true}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managementToken()))
                .andExpect(status().isUnauthorized());

        when(commentService.setLike(1L, 9L, true)).thenReturn(new CommentLikeVO(3, true));
        when(commentService.setLike(1L, 9L, false)).thenReturn(new CommentLikeVO(2, false));

        mockMvc.perform(put(ACCOUNT + "/9/like").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"liked\":true}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.likeCount").value(3))
                .andExpect(jsonPath("$.data.likedByMe").value(true));
        mockMvc.perform(put(ACCOUNT + "/9/like").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"liked\":false}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.likeCount").value(2))
                .andExpect(jsonPath("$.data.likedByMe").value(false));

        verify(commentService).setLike(1L, 9L, true);
        verify(commentService).setLike(1L, 9L, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"liked\":\"true\"}", "{\"liked\":1}"})
    void shouldRejectInvalidLikeBody(String body) throws Exception {
        mockMvc.perform(put(ACCOUNT + "/9/like").contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500));

        verifyNoInteractions(commentService);
    }

    @Test
    void shouldReturn429WithRetryAfterSeconds() throws Exception {
        when(commentService.create(eq(1L), eq(CatalogTarget.of("ANIME", 7L)), any()))
                .thenThrow(WebAuthException.throttled(7));

        mockMvc.perform(post(ACCOUNT).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"content\":\"内容\"}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "7"))
                .andExpect(jsonPath("$.code").value(429))
                .andExpect(jsonPath("$.data.retryAfterSeconds").value(7));
    }

    @Test
    void shouldAllowAdminAndEditorForModeration() throws Exception {
        mockMvc.perform(get(ADMIN)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ADMIN).header(HttpHeaders.AUTHORIZATION, "Bearer " + managementUserToken()))
                .andExpect(status().isForbidden());

        when(commentService.adminComments(1, null, null, null))
                .thenReturn(new CommentPageVO<>(List.of(), 0L, 1, 20, 0));
        mockMvc.perform(get(ADMIN).header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.rows").isArray());
        mockMvc.perform(get(ADMIN).header(HttpHeaders.AUTHORIZATION, "Bearer " + managementToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.rows").isArray());

        mockMvc.perform(post(ADMIN + "/9/hide")).andExpect(status().isUnauthorized());
        mockMvc.perform(post(ADMIN + "/9/hide")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managementUserToken()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(ADMIN + "/9/hide")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + editorToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(post(ADMIN + "/9/hide")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managementToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        verify(commentService, times(2)).adminComments(1, null, null, null);
        verify(commentService, times(2)).hide(9L);
    }

    @Test
    void shouldPassAdminFilters() throws Exception {
        AdminCommentVO row = new AdminCommentVO("9", "BOOK", "书籍三", "HIDDEN",
                "box_0001", "昵称", null, "内容", CREATED);
        when(commentService.adminComments(2, "BOOK", "书籍三", "HIDDEN"))
                .thenReturn(new CommentPageVO<>(List.of(row), 1L, 2, 20, 1));

        mockMvc.perform(get(ADMIN).param("page", "2").param("targetType", "BOOK")
                        .param("targetName", "书籍三").param("visibility", "HIDDEN")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managementToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.rows[0].targetType").value("BOOK"))
                .andExpect(jsonPath("$.data.rows[0].targetName").value("书籍三"))
                .andExpect(jsonPath("$.data.rows[0].username").value("box_0001"))
                .andExpect(jsonPath("$.data.rows[0].nickname").value("昵称"))
                .andExpect(jsonPath("$.data.rows[0].visibility").value("HIDDEN"))
                .andExpect(jsonPath("$.data.rows[0].authorId").doesNotExist())
                .andExpect(jsonPath("$.data.rows[0].targetId").doesNotExist());

        verify(commentService).adminComments(2, "BOOK", "书籍三", "HIDDEN");
    }

    @Test
    void shouldRejectInvalidAdminFilters() throws Exception {
        mockMvc.perform(get(ADMIN).param("visibility", "ALL")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managementToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("visibility 必须为 VISIBLE 或 HIDDEN"));

        mockMvc.perform(get(ADMIN).param("targetType", "MANGA")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + managementToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(500));

        verifyNoInteractions(commentService);
    }

    @Test
    void shouldRejectInvalidContentAndCommentId() throws Exception {
        mockMvc.perform(post(ACCOUNT).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7,\"content\":123}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("评论内容必须为文本"));

        mockMvc.perform(post(ACCOUNT).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"ANIME\",\"targetId\":7}")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("评论内容不能为空"));

        mockMvc.perform(delete(ACCOUNT + "/abc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + webToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("commentId 必须为有效的评论 ID"));

        verifyNoInteractions(commentService);
    }

    private String webToken() {
        return token("USER", "1", "acgbox-web");
    }

    private String managementToken() {
        return token("ADMIN", "1", "acgbox-admin");
    }

    private String managementUserToken() {
        return token("USER", "1", "acgbox-admin");
    }

    private String editorToken() {
        return token("EDITOR", "1", "acgbox-admin");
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
    @Import({SecurityConfig.class, JwtConfig.class, PublicCommentController.class,
            AccountCommentController.class, AdminCommentController.class, GlobalExceptionHandler.class})
    static class TestConfig {
    }
}
