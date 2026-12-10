package org.killze.acgbox.config;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.qcloud.cos.COSClient;
import com.qcloud.cos.exception.CosClientException;
import com.qcloud.cos.model.PutObjectRequest;
import com.qcloud.cos.model.PutObjectResult;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.mapping.Environment;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.killze.acgbox.mapper.UserProfileMapper;
import org.killze.acgbox.controller.WebAccountProfileController;
import org.killze.acgbox.exception.GlobalExceptionHandler;
import org.killze.acgbox.service.impl.ProfileAvatarStorage;
import org.killze.acgbox.service.WebAccountProfileService;
import org.killze.acgbox.service.impl.WebAccountProfileServiceImpl;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.web.MockMultipartFile;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 管理端 JWT 认证和角色权限测试，不连接数据库。
 */
@SpringJUnitWebConfig(SecurityConfigTests.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "jwt.issuer=acgbox-admin",
        "jwt.audience=acgbox-admin"
})
class SecurityConfigTests {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private JwtEncoder jwtEncoder;

    @MockitoBean
    private UserAccountMapper userAccountMapper;

    @MockitoBean
    private org.killze.acgbox.service.ImageUploadService imageUploadService;

    @MockitoBean
    private org.killze.acgbox.service.impl.DataTransferServiceImpl dataTransferService;

    @MockitoBean
    private org.killze.acgbox.service.DataQualityService dataQualityService;

    @MockitoBean
    private org.killze.acgbox.service.SeriesService seriesService;

    @MockitoBean
    private org.killze.acgbox.web.service.PublicCatalogService publicCatalogService;

    @MockitoBean
    private WebAccountProfileService webAccountProfileService;

    private static final String PROFILE = "/web/account/profile";
    private static final String COLLECTION_VISIBILITY = "/web/account/collection-visibility";

    private UserAccount userAccount;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        // 初始化实体映射，并模拟每次请求查询到的当前账号，不连接真实数据库。
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), UserAccount.class
        );
        userAccount = UserAccount.builder()
                .id(1L)
                .role("ADMIN")
                .enabled(true)
                .tokenVersion(0L)
                .build();
        when(userAccountMapper.selectOne(any())).thenReturn(userAccount);

        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "EDITOR"})
    void shouldAllowManagementRolesToReadContent(String role) throws Exception {
        userAccount.setRole(role);

        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken(role)))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "EDITOR"})
    void shouldAllowManagementRolesToModifyContent(String role) throws Exception {
        userAccount.setRole(role);

        mockMvc.perform(post("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken(role)))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));
    }

    @Test
    void shouldRejectUserRoleToken() throws Exception {
        userAccount.setRole("USER");

        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken("USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldRejectAnonymousBusinessRequest() throws Exception {
        mockMvc.perform(get("/security-test/content"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(userAccountMapper);
    }

    @Test
    void shouldRejectInvalidToken() throws Exception {
        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(userAccountMapper);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/admin/login/username", "/admin/login/email-password",
            "/admin/login/email-code/send", "/admin/login/email-code"})
    void shouldAllowAnonymousLoginRequests(String path) throws Exception {
        mockMvc.perform(post(path))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));

        verifyNoInteractions(userAccountMapper);
    }

    @Test
    void shouldAllowAdminToManageUsers() throws Exception {
        String token = createToken("ADMIN");

        mockMvc.perform(get("/admin/users/security-test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());
        mockMvc.perform(post("/admin/users/security-test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"EDITOR", "USER"})
    void shouldRejectNonAdminAccessToUserManagement(String role) throws Exception {
        userAccount.setRole(role);
        String token = createToken(role);

        mockMvc.perform(get("/admin/users/security-test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/admin/users/security-test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldApplyRoleDowngradeOnNextRequestWithSameToken() throws Exception {
        String token = createToken("ADMIN");
        mockMvc.perform(get("/admin/users/security-test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        userAccount.setRole("EDITOR");
        userAccount.setTokenVersion(1L);

        mockMvc.perform(get("/admin/users/security-test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken("EDITOR")))
                .andExpect(status().isOk());

        verify(userAccountMapper, times(4)).selectOne(any());
    }

    @Test
    void shouldRejectContentAfterRoleChangesToUser() throws Exception {
        String token = createToken("ADMIN");
        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        userAccount.setRole("USER");
        userAccount.setTokenVersion(1L);

        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken("USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldApplyRoleUpgradeOnNextRequestWithSameToken() throws Exception {
        userAccount.setRole("EDITOR");
        String token = createToken("EDITOR");
        mockMvc.perform(get("/admin/users/security-test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden());

        userAccount.setRole("ADMIN");
        userAccount.setTokenVersion(1L);

        mockMvc.perform(get("/admin/users/security-test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/users/security-test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken("ADMIN")))
                .andExpect(status().isOk());

        verify(userAccountMapper, times(3)).selectOne(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "EDITOR"})
    void shouldRejectAccountAfterItIsDisabled(String role) throws Exception {
        userAccount.setRole(role);
        String token = createToken(role);
        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        userAccount.setEnabled(false);
        userAccount.setTokenVersion(1L);

        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());

        verify(userAccountMapper, times(2)).selectOne(any());
    }

    @Test
    void shouldRejectAccountAfterItIsDeleted() throws Exception {
        String token = createToken("ADMIN");
        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        when(userAccountMapper.selectOne(any())).thenReturn(null);

        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRestoreAccessAfterAccountIsEnabled() throws Exception {
        userAccount.setEnabled(false);
        String token = createToken("ADMIN");
        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());

        userAccount.setEnabled(true);
        userAccount.setTokenVersion(1L);

        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken("ADMIN")))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"abc", "9223372036854775808"})
    void shouldRejectMissingOrInvalidAccountId(String subject) throws Exception {
        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken("ADMIN", subject)))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(userAccountMapper);
    }


    /**
     * 使用独立的测试密钥签发令牌，验证实际的解码和角色转换流程。
     */
    private String createToken(String role) {
        return createToken(role, "1");
    }

    /**
     * 支持省略或替换账号 ID，验证非法令牌不会进入账号查询。
     */
    private String createToken(String role, String subject) {
        return createToken(role, subject, userAccount.getTokenVersion());
    }

    /**
     * 支持构造缺失或非法的版本号，确保不能兼容放行旧令牌。
     */
    private String createToken(String role, String subject, Object tokenVersion) {
        return createToken(role, subject, tokenVersion, "acgbox-admin");
    }

    private String createToken(String role, String subject, Object tokenVersion, String audience) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer("acgbox-admin")
                .audience(List.of(audience))
                .issuedAt(now)
                .expiresAt(now.plusSeconds(60))
                .claim("role", role);
        if (subject != null) {
            claims.subject(subject);
        }
        if (tokenVersion != null) {
            claims.claim("token_version", tokenVersion);
        }
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    @Test
    void shouldRejectTokenWithoutVersion() throws Exception {
        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken("ADMIN", "1", null)))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(userAccountMapper);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "abc"})
    void shouldRejectNonNumericVersion(String tokenVersion) throws Exception {
        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken("ADMIN", "1", tokenVersion)))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(userAccountMapper);
    }

    @Test
    void shouldRejectFractionalVersionWithoutTruncatingIt() throws Exception {
        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken("ADMIN", "1", 0.5)))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(userAccountMapper);
    }

    @Test
    void shouldRejectTokenAfterPasswordVersionChanges() throws Exception {
        String token = createToken("ADMIN");
        userAccount.setTokenVersion(1L);

        mockMvc.perform(get("/security-test/content")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldUseSignedRoleWhenVersionMatchesWithoutReadingDatabaseRole() throws Exception {
        userAccount.setRole(null);

        mockMvc.perform(get("/admin/users/security-test")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken("ADMIN")))
                .andExpect(status().isOk());
    }

    @TestConfiguration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, JwtConfig.class, TestController.class,
            org.killze.acgbox.controller.ImageUploadController.class, org.killze.acgbox.controller.DataTransferController.class,
            org.killze.acgbox.controller.DataQualityController.class, org.killze.acgbox.controller.SeriesController.class,
            org.killze.acgbox.web.controller.PublicCatalogController.class,
            WebAccountProfileController.class, GlobalExceptionHandler.class})
    static class TestConfig {
    }

    /** 两个资料接口拒绝匿名和管理端令牌，现有后台权限不变。 */
    @Test
    void ownProfileRejectsAnonymousAndWrongAudienceBeforeProcessingMultipart() throws Exception {
        mockMvc.perform(get(PROFILE)).andExpect(status().isUnauthorized());
        mockMvc.perform(profileForm(null, "", "", "REPLACE")).andExpect(status().isUnauthorized());
        String management = createToken("ADMIN");
        mockMvc.perform(get(PROFILE).header(HttpHeaders.AUTHORIZATION, "Bearer " + management))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(profileForm(management, "", "", "REPLACE")).andExpect(status().isUnauthorized());
        String web = createToken("ADMIN", "1", 0L, "acgbox-web");
        mockMvc.perform(get("/security-test/content").header(HttpHeaders.AUTHORIZATION, "Bearer " + web))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(PROFILE + "/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + web))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(webAccountProfileService);
    }

    /** 仅精确的本人设置入口接受公开站凭证，且只接受明确的 JSON 布尔值。 */
    @Test
    void collectionVisibilityRejectsAnonymousWrongAudienceAndInvalidSetting() throws Exception {
        mockMvc.perform(get(COLLECTION_VISIBILITY)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(COLLECTION_VISIBILITY).contentType("application/json").content("{\"collectionPublic\":true}"))
                .andExpect(status().isUnauthorized());
        String management = createToken("ADMIN");
        mockMvc.perform(get(COLLECTION_VISIBILITY).header(HttpHeaders.AUTHORIZATION, "Bearer " + management))
                .andExpect(status().isUnauthorized());
        saveCollectionVisibility(management, "{\"collectionPublic\":true}").andExpect(status().isUnauthorized());
        String web = createToken("USER", "1", 0L, "acgbox-web");
        mockMvc.perform(get(COLLECTION_VISIBILITY + "/2").header(HttpHeaders.AUTHORIZATION, "Bearer " + web))
                .andExpect(status().isUnauthorized());
        for (String body : List.of("{}", "{\"collectionPublic\":null}", "{\"collectionPublic\":\"true\"}",
                "{\"collectionPublic\":1}")) {
            saveCollectionVisibility(web, body).andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                    .andExpect(jsonPath("$.message").value("collectionPublic 必须为布尔值"));
        }
        verifyNoInteractions(webAccountProfileService);
    }

    /** 旧资料按迁移默认私密，新账号读取不建行，两类保存均不覆盖另一类字段。 */
    @Test
    @EnabledIfEnvironmentVariable(named = "ACGBOX_TEST_PROFILE_PG_PORT", matches = "[0-9]+")
    void collectionVisibilityAndProfileRemainIndependentOnPostgresql() throws Exception {
        var db = profileFixture().jdbc();
        String reader = createToken("USER", "1", 0L, "acgbox-web");
        String editor = createToken("EDITOR", "2", 0L, "acgbox-web");
        String admin = createToken("ADMIN", "3", 0L, "acgbox-web");
        db.update("""
                INSERT INTO user_profile (user_id, nickname, bio, avatar_url, updated_at)
                VALUES (1, '已有昵称', '已有简介', 'https://img.example.invalid/avatar/old.png', '2000-01-01')
                """);
        new ResourceDatabasePopulator(new FileSystemResource("../sql/20261205_add_user_collection_visibility.sql"))
                .execute(db.getDataSource());

        readCollectionVisibility(reader, false);
        readCollectionVisibility(editor, false);
        readCollectionVisibility(admin, false);
        org.junit.jupiter.api.Assertions.assertEquals(1, db.queryForObject("SELECT count(*) FROM user_profile", Integer.class));

        saveCollectionVisibility(reader, "{\"collectionPublic\":true,\"userId\":2}").andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200)).andExpect(jsonPath("$.data.collectionPublic").value(true))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        readCollectionVisibility(reader, true);
        readCollectionVisibility(editor, false);
        readProfile(reader).andExpect(jsonPath("$.data.nickname").value("已有昵称"))
                .andExpect(jsonPath("$.data.bio").value("已有简介"))
                .andExpect(jsonPath("$.data.avatarUrl").value("https://img.example.invalid/avatar/old.png"));
        var updated = db.queryForObject("SELECT updated_at FROM user_profile WHERE user_id=1", java.sql.Timestamp.class);
        org.junit.jupiter.api.Assertions.assertTrue(updated.after(java.sql.Timestamp.valueOf("2000-01-01 00:00:00")));
        saveCollectionVisibility(reader, "{\"collectionPublic\":true}").andExpect(jsonPath("$.code").value(200));
        org.junit.jupiter.api.Assertions.assertEquals(updated, db.queryForObject(
                "SELECT updated_at FROM user_profile WHERE user_id=1", java.sql.Timestamp.class));

        mockMvc.perform(profileForm(reader, "新昵称", "新简介", "KEEP")).andExpect(jsonPath("$.code").value(200));
        readCollectionVisibility(reader, true);
        saveCollectionVisibility(reader, "{\"collectionPublic\":false}").andExpect(jsonPath("$.data.collectionPublic").value(false));
        readCollectionVisibility(reader, false);
        saveCollectionVisibility(editor, "{\"collectionPublic\":true}").andExpect(jsonPath("$.data.collectionPublic").value(true));
        readCollectionVisibility(editor, true);
        readProfile(editor).andExpect(jsonPath("$.data.nickname").isEmpty()).andExpect(jsonPath("$.data.avatarUrl").isEmpty());
        readCollectionVisibility(reader, false);

        db.update("UPDATE user_account SET enabled=false WHERE id=2");
        saveCollectionVisibility(editor, "{\"collectionPublic\":false}").andExpect(status().isUnauthorized());
        db.update("DELETE FROM user_account WHERE id=3");
        mockMvc.perform(get(COLLECTION_VISIBILITY).header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions saveCollectionVisibility(String token, String body) throws Exception {
        return mockMvc.perform(post(COLLECTION_VISIBILITY).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType("application/json").content(body));
    }

    private void readCollectionVisibility(String token, boolean expected) throws Exception {
        mockMvc.perform(get(COLLECTION_VISIBILITY).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.collectionPublic").value(expected))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
    }

    /** 通过公开站 JWT 和真实 PostgreSQL 验证资料、头像及失败回滚；COS 使用替身。 */
    @Test
    @EnabledIfEnvironmentVariable(named = "ACGBOX_TEST_PROFILE_PG_PORT", matches = "[0-9]+")
    void profileReadsAndSavesOnlyTheCurrentAccountAndPreservesAvatarOnFailure() throws Exception {
        var fixture = profileFixture();
        var db = fixture.jdbc();
        var cos = fixture.cos();
        String reader = createToken("USER", "1", 0L, "acgbox-web");
        String editor = createToken("EDITOR", "2", 0L, "acgbox-web");
        String admin = createToken("ADMIN", "3", 0L, "acgbox-web");

        readProfile(reader).andExpect(jsonPath("$.data.username").value("box_0001"))
                .andExpect(jsonPath("$.data.nickname").isEmpty()).andExpect(jsonPath("$.data.bio").isEmpty())
                .andExpect(jsonPath("$.data.avatarUrl").isEmpty()).andExpect(jsonPath("$.data.maskedEmail").value("r***@example.invalid"))
                .andExpect(jsonPath("$.data.emailVerified").value(true)).andExpect(jsonPath("$.data.email").doesNotExist());
        org.junit.jupiter.api.Assertions.assertEquals(0, db.queryForObject("SELECT count(*) FROM user_profile", Integer.class));
        readProfile(editor).andExpect(jsonPath("$.data.maskedEmail").value("***@example.invalid"))
                .andExpect(jsonPath("$.data.emailVerified").value(false));
        readProfile(admin).andExpect(jsonPath("$.data.username").value("box_0003"));

        String nick = new String(Character.toChars(0x1F31F)).repeat(20);
        String bio = "第一行\n第二行";
        var png = avatarImage(512, "png");
        var first = mockMvc.perform(profileForm(reader, " " + nick + " ", bio, "REPLACE")
                .file(png).param("userId", "2").param("avatarUrl", "https://untrusted.invalid/x"))
                .andExpect(jsonPath("$.code").value(200)).andExpect(jsonPath("$.data.nickname").value(nick))
                .andExpect(jsonPath("$.data.bio").value(bio)).andReturn().getResponse();
        String oldUrl = com.jayway.jsonpath.JsonPath.read(first.getContentAsString(), "$.data.avatarUrl");
        org.junit.jupiter.api.Assertions.assertTrue(oldUrl.matches("https://img\\.example\\.invalid/avatar/[a-f0-9]{32}\\.png"));
        mockMvc.perform(profileForm(editor, nick, "", "KEEP")).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.avatarUrl").isEmpty());
        mockMvc.perform(profileForm(reader, nick + "a", bio, "KEEP")).andExpect(jsonPath("$.code").value(500));
        mockMvc.perform(profileForm(reader, nick, "字".repeat(161), "KEEP")).andExpect(jsonPath("$.code").value(500));
        mockMvc.perform(profileForm(reader, "名字", "字".repeat(160), "KEEP"))
                .andExpect(jsonPath("$.data.avatarUrl").value(oldUrl));
        readProfile(reader).andExpect(jsonPath("$.data.nickname").value("名字")).andExpect(jsonPath("$.data.avatarUrl").value(oldUrl));

        mockMvc.perform(profileForm(reader, "", "", "REPLACE").file(avatarImage(511, "png")))
                .andExpect(jsonPath("$.code").value(500));
        mockMvc.perform(profileForm(reader, "", "", "REPLACE").file(new MockMultipartFile("avatar", "fake.png", "image/png", new byte[]{1, 2})))
                .andExpect(jsonPath("$.code").value(500));
        mockMvc.perform(profileForm(reader, "", "", "REPLACE").file(new MockMultipartFile("avatar", new byte[2 * 1024 * 1024 + 1])))
                .andExpect(status().is(413)).andExpect(jsonPath("$.message").value("头像文件不能超过 2 MiB"));
        mockMvc.perform(profileForm(reader, "", "", "RESET").file(png)).andExpect(jsonPath("$.code").value(500));

        when(cos.putObject(any(PutObjectRequest.class))).thenThrow(new CosClientException("模拟上传失败"));
        mockMvc.perform(profileForm(reader, "失败", "", "REPLACE").file(png)).andExpect(jsonPath("$.code").value(500));
        readProfile(reader).andExpect(jsonPath("$.data.avatarUrl").value(oldUrl)).andExpect(jsonPath("$.data.nickname").value("名字"));
        org.mockito.Mockito.clearInvocations(cos);
        org.mockito.Mockito.doReturn(uploadResult()).when(cos).putObject(any(PutObjectRequest.class));
        db.execute("ALTER TABLE user_profile ADD CONSTRAINT fixture_reject_nickname CHECK (nickname <> '回滚')");
        mockMvc.perform(profileForm(reader, "回滚", "", "REPLACE").file(png)).andExpect(jsonPath("$.code").value(500));
        var put = org.mockito.ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(cos).putObject(put.capture());
        verify(cos).deleteObject("fixture-123", put.getValue().getKey());
        verify(cos, never()).deleteObject("fixture-123", oldUrl.substring(oldUrl.indexOf("/avatar/") + 1));
        readProfile(reader).andExpect(jsonPath("$.data.avatarUrl").value(oldUrl));

        fixture.properties().setEnabled(false);
        mockMvc.perform(profileForm(reader, "", "\n", "RESET")).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.avatarUrl").isEmpty()).andExpect(jsonPath("$.data.nickname").isEmpty());
        readProfile(editor).andExpect(jsonPath("$.data.nickname").value(nick));
        db.update("UPDATE user_account SET token_version=1 WHERE id=1");
        mockMvc.perform(get(PROFILE).header(HttpHeaders.AUTHORIZATION, "Bearer " + reader)).andExpect(status().isUnauthorized());
    }

    /** 两次并发首次保存只有一条记录，KEEP 不覆盖另一请求的新头像。 */
    @Test
    @EnabledIfEnvironmentVariable(named = "ACGBOX_TEST_PROFILE_PG_PORT", matches = "[0-9]+")
    void concurrentFirstProfileSavesKeepTheCurrentAvatar() throws Exception {
        var fixture = profileFixture();
        String token = createToken("ADMIN", "3", 0L, "acgbox-web");
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var keep = workers.submit(() -> {
                start.await();
                return mockMvc.perform(profileForm(token, "保留", "", "KEEP")).andExpect(jsonPath("$.code").value(200)).andReturn();
            });
            var replace = workers.submit(() -> {
                start.await();
                return mockMvc.perform(profileForm(token, "更换", "", "REPLACE").file(avatarImage(512, "jpeg")))
                        .andExpect(jsonPath("$.code").value(200)).andReturn();
            });
            start.countDown();
            keep.get(15, TimeUnit.SECONDS);
            replace.get(15, TimeUnit.SECONDS);
        }
        org.junit.jupiter.api.Assertions.assertEquals(1, fixture.jdbc().queryForObject(
                "SELECT count(*) FROM user_profile WHERE user_id=3 AND avatar_url LIKE '%.jpg'", Integer.class));
        var created = fixture.jdbc().queryForObject("SELECT created_at FROM user_profile WHERE user_id=3", java.sql.Timestamp.class);
        mockMvc.perform(profileForm(token, "仍保留", "", "KEEP")).andExpect(jsonPath("$.code").value(200));
        org.junit.jupiter.api.Assertions.assertEquals(created,
                fixture.jdbc().queryForObject("SELECT created_at FROM user_profile WHERE user_id=3", java.sql.Timestamp.class));
        org.junit.jupiter.api.Assertions.assertTrue(fixture.jdbc().queryForObject(
                "SELECT updated_at >= created_at FROM user_profile WHERE user_id=3", Boolean.class));
    }

    /** 只接受本轮临时容器的固定测试库名和显式端口，生产配置不会被读取。 */
    private ProfileFixture profileFixture() {
        var source = new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:"
                + Integer.parseInt(System.getenv("ACGBOX_TEST_PROFILE_PG_PORT")) + "/acgbox_profile_test",
                "acgbox_test", "acgbox_profile_test");
        var db = new JdbcTemplate(source);
        db.execute("""
                CREATE TABLE IF NOT EXISTS user_account (
                    id bigint PRIMARY KEY, username varchar(50) NOT NULL, email varchar(254),
                    email_verified_at timestamp, role varchar(20) NOT NULL,
                    enabled boolean NOT NULL DEFAULT true, token_version bigint NOT NULL DEFAULT 0
                )
                """);
        new ResourceDatabasePopulator(new FileSystemResource("../sql/20261204_create_user_profile.sql")).execute(source);
        // 每个用例从旧结构开始，资料编辑的回归测试不会误用新隐私列。
        db.execute("ALTER TABLE user_profile DROP COLUMN IF EXISTS collection_public");
        db.execute("ALTER TABLE user_profile DROP CONSTRAINT IF EXISTS fixture_reject_nickname");
        db.execute("TRUNCATE user_profile, user_account");
        db.update("""
                INSERT INTO user_account (id, username, email, email_verified_at, role)
                VALUES (1, 'box_0001', 'reader@example.invalid', CURRENT_TIMESTAMP, 'USER'),
                       (2, 'box_0002', 'e@example.invalid', NULL, 'EDITOR'),
                       (3, 'box_0003', NULL, NULL, 'ADMIN')
                """);
        var configuration = new MybatisConfiguration(new Environment("profile", new SpringManagedTransactionFactory(), source));
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(UserAccountMapper.class);
        configuration.addMapper(UserProfileMapper.class);
        var session = new SqlSessionTemplate(new MybatisSqlSessionFactoryBuilder().build(configuration));
        var accounts = session.getMapper(UserAccountMapper.class);
        doAnswer(call -> accounts.selectOne(call.getArgument(0))).when(userAccountMapper).selectOne(any());
        var props = new CosStorageProperties();
        props.setEnabled(true);
        props.setBucket("fixture-123");
        props.setPublicBaseUrl("https://img.example.invalid");
        var cos = mock(COSClient.class);
        when(cos.putObject(any(PutObjectRequest.class))).thenReturn(uploadResult());
        var clients = new StaticListableBeanFactory(Map.of("cos", cos)).getBeanProvider(COSClient.class);
        var service = new WebAccountProfileServiceImpl(accounts, session.getMapper(UserProfileMapper.class),
                new ProfileAvatarStorage(props, clients), new DataSourceTransactionManager(source));
        doAnswer(call -> service.get(call.getArgument(0), call.getArgument(1)))
                .when(webAccountProfileService).get(anyLong(), anyLong());
        doAnswer(call -> service.save(call.getArgument(0), call.getArgument(1), call.getArgument(2), call.getArgument(3)))
                .when(webAccountProfileService).save(anyLong(), anyLong(), any(), org.mockito.ArgumentMatchers.nullable(org.springframework.web.multipart.MultipartFile.class));
        doAnswer(call -> service.getCollectionVisibility(call.getArgument(0), call.getArgument(1)))
                .when(webAccountProfileService).getCollectionVisibility(anyLong(), anyLong());
        doAnswer(call -> {
            service.saveCollectionVisibility(call.getArgument(0), call.getArgument(1), call.getArgument(2));
            return null;
        }).when(webAccountProfileService).saveCollectionVisibility(anyLong(), anyLong(), org.mockito.ArgumentMatchers.anyBoolean());
        return new ProfileFixture(db, props, cos);
    }

    private ResultActions readProfile(String token) throws Exception {
        return mockMvc.perform(get(PROFILE).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));
    }

    private MockMultipartHttpServletRequestBuilder profileForm(String token, String nickname, String bio, String action) {
        var request = multipart(PROFILE);
        request.servletPath(PROFILE).param("nickname", nickname).param("bio", bio).param("avatarAction", action);
        if (token != null) request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        return request;
    }

    private MockMultipartFile avatarImage(int size, String format) throws java.io.IOException {
        var image = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var bytes = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, format, bytes);
        return new MockMultipartFile("avatar", "untrusted-name", "application/octet-stream", bytes.toByteArray());
    }

    private PutObjectResult uploadResult() {
        var result = new PutObjectResult();
        result.setETag("fixture-etag");
        return result;
    }

    private record ProfileFixture(JdbcTemplate jdbc, CosStorageProperties properties, COSClient cos) { }

    /** 游客可读目录；只有同路径的 GET 才豁免认证。 */
    @ParameterizedTest
    @ValueSource(strings = {"/web/anime/page", "/web/book/page", "/web/anime/filters", "/web/book/filters"})
    void publicCatalogAllowsAnonymousReadsOnly(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(status().isOk());
        mockMvc.perform(post(path)).andExpect(status().isUnauthorized());
    }

    /** 未登录能访问详情并得到业务 404，而非认证错误。 */
    @ParameterizedTest
    @ValueSource(strings = {"/web/anime/detail/1", "/web/book/detail/1"})
    void publicDetailAllowsAnonymousReadsOnly(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(status().isNotFound());
        mockMvc.perform(post(path)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(path + "/other")).andExpect(status().isUnauthorized());
    }

    /** 公开目录不扩大管理端或尚未发布的用户端权限。 */
    @Test
    void catalogPermissionsDoNotExposeOtherRoutes() throws Exception {
        mockMvc.perform(get("/web/anime/1")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/anime/page")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/book/page")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "EDITOR", "USER", "ANONYMOUS"})
    void dataQualityUsesExistingContentPermissions(String role) throws Exception {
        var request = get("/data-quality/page").param("targetType", "ANIME").param("ruleCodes", "MISSING_COVER");
        if (!role.equals("ANONYMOUS")) request.header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken(role));
        mockMvc.perform(request).andExpect(switch (role) {
            case "USER" -> status().isForbidden();
            case "ANONYMOUS" -> status().isUnauthorized();
            default -> status().isOk();
        });
        if (role.equals("USER") || role.equals("ANONYMOUS")) verifyNoInteractions(dataQualityService);
        else verify(dataQualityService).pageDataQuality(any());
    }

    /** 系列关联作品与其他内容详情使用相同的管理角色。 */
    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "EDITOR", "USER", "ANONYMOUS"})
    void seriesWorksUsesExistingContentPermissions(String role) throws Exception {
        var request = get("/series/7/works");
        if (!role.equals("ANONYMOUS")) request.header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken(role));
        mockMvc.perform(request).andExpect(switch (role) {
            case "USER" -> status().isForbidden();
            case "ANONYMOUS" -> status().isUnauthorized();
            default -> status().isOk();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "EDITOR", "USER"})
    void dataTransferKeepsManagementRolePermissions(String role) throws Exception {
        when(dataTransferService.template("ANIME", "ANIME")).thenReturn(
                new org.killze.acgbox.service.impl.DataTransferServiceImpl.Download("template.xlsx", new byte[]{1}));
        mockMvc.perform(get("/data-transfer/anime/template").servletPath("/data-transfer/anime/template")
                        .param("targetType", "ANIME").header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken(role)))
                .andExpect(role.equals("USER") ? status().isForbidden() : status().isOk());
        if (role.equals("USER")) verifyNoInteractions(dataTransferService);
    }

    @Test
    void dataTransferRejectsAnonymousBeforeReadingFilesOrDatabase() throws Exception {
        mockMvc.perform(get("/data-transfer/book/template").param("targetType", "BOOK"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(dataTransferService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "EDITOR", "USER"})
    void imageUploadUsesActualControllerAndExistingContentPermissions(String role) throws Exception {
        var file = new org.springframework.mock.web.MockMultipartFile("file", "cover.png", "image/png", new byte[]{1});
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/uploads/images")
                        .file(file).param("targetType", "ANIME")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + createToken(role)))
                .andExpect(role.equals("USER") ? status().isForbidden() : status().isOk());
        if (role.equals("USER")) {
            verifyNoInteractions(imageUploadService);
        } else {
            verify(imageUploadService).uploadImage(file, "ANIME");
        }
    }

    @Test
    void imageUploadRejectsAnonymousInvalidAndRevokedTokensBeforeBusiness() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/uploads/images"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/uploads/images")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
        String token = createToken("ADMIN");
        userAccount.setTokenVersion(1L);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/uploads/images")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(imageUploadService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "EDITOR", "USER"})
    void bookRoutesKeepContentManagementRoleRules(String role) throws Exception {
        String token = createToken(role);
        for (String path : java.util.List.of("/book/page", "/book-type/list")) {
            mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(role.equals("USER") ? status().isForbidden() : status().isOk());
        }
        for (String path : java.util.List.of("/book/create", "/book-type/create")) {
            mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                    .andExpect(role.equals("USER") ? status().isForbidden() : status().isOk());
        }
    }

    /**
     * 仅在本测试上下文注册的接口，不参与正式应用的组件扫描。
     */
    @TestComponent
    @RestController
    static class TestController {

        @GetMapping({"/security-test/content", "/admin/users/security-test", "/book/page", "/book-type/list"})
        public String getContent() {
            return "ok";
        }

        @PostMapping({"/security-test/content", "/admin/users/security-test", "/admin/login/username",
                "/admin/login/email-password", "/admin/login/email-code/send", "/admin/login/email-code",
                "/book/create", "/book-type/create"})
        public String postContent() {
            return "ok";
        }
    }
}
