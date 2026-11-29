package org.killze.acgbox.controller;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.jayway.jsonpath.JsonPath;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.killze.acgbox.config.JwtConfig;
import org.killze.acgbox.config.SecurityConfig;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.exception.GlobalExceptionHandler;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.killze.acgbox.service.impl.EmailVerificationServiceImpl;
import org.killze.acgbox.service.impl.JwtServiceImpl;
import org.killze.acgbox.service.impl.LoginServiceImpl;
import org.killze.acgbox.service.impl.WebLoginServiceImpl;
import org.killze.acgbox.web.controller.PublicCatalogController;
import org.killze.acgbox.web.service.PublicCatalogService;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 公开站邮箱密码与邮箱验证码登录、公开站与管理端 JWT 隔离测试。
 *
 * 使用真实 Spring Security 过滤器链；Redis、邮件和数据库使用模拟对象，不连接真实服务。
 */
@SpringJUnitWebConfig(WebLoginControllerTests.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "jwt.issuer=acgbox-admin",
        "jwt.audience=acgbox-admin",
        "jwt.web-audience=acgbox-web",
        "jwt.expiration=7200",
        "account-email.enabled=true",
        "account-email.from=noreply@example.com"
})
class WebLoginControllerTests {

    private static final String SECRET = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";
    private static final String EMAIL = "Reader@Example.com";
    private static final String PASSWORD = "Reader-Pass-1";
    private static final String PASSWORD_BODY =
            "{\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD + "\"}";
    private static final String SEND_BODY = "{\"email\":\"" + EMAIL + "\"}";

    @Autowired
    private WebApplicationContext context;

    /** 管理端解码器，只接受 jwt.audience。 */
    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private EmailVerificationServiceImpl emailVerificationService;

    @MockitoBean
    private UserAccountMapper mapper;

    @MockitoBean
    private StringRedisTemplate redis;

    @MockitoBean
    private JavaMailSender mailSender;

    @MockitoBean
    private PublicCatalogService publicCatalogService;

    private MockMvc mockMvc;
    private UserAccount account;
    private Map<String, String> digests;
    /** 仅用于读取公开站令牌声明，不配置受众校验；受众隔离由管理端解码器验证。 */
    private JwtDecoder claimsDecoder;

    @BeforeEach
    void setUp() {
        // 初始化实体映射，并模拟按邮箱或 ID 查询当前账号，不连接真实数据库。
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), UserAccount.class);
        account = UserAccount.builder().id(2L).username("Reader").email(EMAIL)
                .passwordHash(new BCryptPasswordEncoder(4).encode(PASSWORD))
                .role("USER").enabled(true).tokenVersion(7L).build();
        when(mapper.selectOne(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<UserAccount> query = invocation.getArgument(0);
            query.getSqlSegment();
            if (query.getSqlSegment().contains("email =")) {
                return query.getParamNameValuePairs().containsValue(account.getEmail()) ? account : null;
            }
            return account;
        });
        digests = new HashMap<>();
        // 模拟摘要的存取及单次消费，不实际运行 Lua 或访问 Redis。
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenAnswer(invocation -> {
                    List<String> keys = invocation.getArgument(1);
                    String digest = invocation.getArgument(2);
                    if (keys.size() == 3) {
                        digests.put(keys.get(2), digest);
                        return 1L;
                    }
                    if (!Objects.equals(digests.get(keys.getFirst()), digest)) {
                        return 0L;
                    }
                    digests.remove(keys.getFirst());
                    return 1L;
                });
        ReflectionTestUtils.setField(emailVerificationService, "enabled", true);
        claimsDecoder = NimbusJwtDecoder.withSecretKey(new JwtConfig().secretKey(SECRET))
                .macAlgorithm(MacAlgorithm.HS256).build();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "EDITOR", "ADMIN"})
    void shouldLoginEachRoleWithPasswordAndRejectWebTokenOnManagementApi(String role) throws Exception {
        account.setRole(role);

        MvcResult result = mockMvc.perform(post("/web/login/email-password")
                        .contentType(MediaType.APPLICATION_JSON).content(PASSWORD_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(2))
                .andExpect(jsonPath("$.data.username").value("Reader"))
                .andExpect(jsonPath("$.data.role").value(role))
                .andExpect(jsonPath("$.data.expiresIn").value(7200))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andReturn();

        String token = readToken(result);
        Jwt jwt = claimsDecoder.decode(token);
        assertEquals("2", jwt.getSubject());
        assertEquals(7L, ((Number) jwt.getClaim("token_version")).longValue());
        assertEquals(role, jwt.getClaimAsString("role"));
        assertTrue(jwt.getAudience().contains("acgbox-web"));
        assertFalse(jwt.getAudience().contains("acgbox-admin"));

        // 公开站令牌即使角色是 ADMIN，也不能被管理端解码器接受。
        assertThrows(JwtException.class, () -> jwtDecoder.decode(token));
        mockMvc.perform(get("/web-login-test/admin").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/admin/users/web-login-test").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "EDITOR", "ADMIN"})
    void shouldLoginEachRoleWithCodeAndRejectWebTokenOnManagementApi(String role) throws Exception {
        account.setRole(role);
        sendCode();
        String code = readLastMailCode();

        MvcResult result = mockMvc.perform(post("/web/login/email-code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"" + code + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.role").value(role))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andReturn();

        String token = readToken(result);
        assertEquals(role, claimsDecoder.decode(token).getClaimAsString("role"));
        assertThrows(JwtException.class, () -> jwtDecoder.decode(token));
        mockMvc.perform(get("/web-login-test/admin").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldKeepManagementCredentialsIssuedAndAccepted() throws Exception {
        account.setRole("ADMIN");

        MvcResult result = mockMvc.perform(post("/admin/login/email-password")
                        .contentType(MediaType.APPLICATION_JSON).content(PASSWORD_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200)).andReturn();
        String token = readToken(result);

        // 管理端令牌保持原受众和原权限，公开站路由与后台路由都能正常识别。
        assertTrue(jwtDecoder.decode(token).getAudience().contains("acgbox-admin"));
        assertFalse(claimsDecoder.decode(token).getAudience().contains("acgbox-web"));
        mockMvc.perform(get("/web-login-test/admin").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());
        mockMvc.perform(get("/admin/users/web-login-test").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());
    }

    @Test
    void shouldKeepLegacyWebTokenWithManagementAudienceHarmless() throws Exception {
        // 旧版公开站令牌使用管理端受众且只可能是 USER，本次不做来源区分，仅受角色限制。
        String token = createLegacyToken("USER");

        assertTrue(jwtDecoder.decode(token).getAudience().contains("acgbox-admin"));
        mockMvc.perform(get("/web-login-test/admin").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/users/web-login-test").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldRejectDisabledAccountForBothMethods() throws Exception {
        account.setEnabled(false);

        mockMvc.perform(post("/web/login/email-password").contentType(MediaType.APPLICATION_JSON).content(PASSWORD_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("邮箱或密码错误"))
                .andExpect(jsonPath("$.data.token").doesNotExist());
        mockMvc.perform(post("/web/login/email-code/send").contentType(MediaType.APPLICATION_JSON).content(SEND_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(post("/web/login/email-code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"123456\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("验证码错误或已过期，请重新获取"));
        verifyNoInteractions(redis, mailSender);
    }

    @Test
    void shouldRejectWrongPasswordAndUnsupportedRoleWithGenericMessage() throws Exception {
        mockMvc.perform(post("/web/login/email-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"password\":\"wrong\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("邮箱或密码错误"));

        account.setRole("GUEST");
        mockMvc.perform(post("/web/login/email-password").contentType(MediaType.APPLICATION_JSON).content(PASSWORD_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("邮箱或密码错误"));
    }

    @Test
    void shouldNotSendCodeOrExposeAccountState() throws Exception {
        for (String state : List.of("unknown", "disabled", "GUEST", "case")) {
            account = UserAccount.builder().id(2L).username("Reader").email(EMAIL)
                    .passwordHash(account.getPasswordHash()).role("USER").enabled(true).tokenVersion(7L).build();
            switch (state) {
                case "unknown" -> account.setEmail("Other@Example.com");
                case "disabled" -> account.setEnabled(false);
                case "GUEST" -> account.setRole("GUEST");
                default -> account.setEmail("reader@example.com");
            }

            mockMvc.perform(post("/web/login/email-code/send").contentType(MediaType.APPLICATION_JSON).content(SEND_BODY))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.token").doesNotExist());
            verifyNoInteractions(redis, mailSender);
        }
    }

    @Test
    void shouldSendCodeAndLoginOnceWithWebLoginPurpose() throws Exception {
        sendCode();
        assertEquals(1, digests.size());
        assertTrue(digests.keySet().iterator().next().contains("{2}:code:7:WEB_LOGIN:"));
        String code = readLastMailCode();
        assertEquals(EMAIL, readLastMail().getTo()[0]);
        assertTrue(readLastMail().getText().contains("使用邮箱验证码登录公开站"));

        mockMvc.perform(post("/web/login/email-code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"" + code + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.role").value("USER"));
        assertTrue(digests.isEmpty());

        // 验证码一次性消费，重复使用返回统一凭据错误。
        assertWebLoginRejected(code);
        verify(mapper, never()).insert(any(UserAccount.class));
    }

    @Test
    void shouldSendAndLoginAdminCreatedEditorWithoutVerifiedEmail() throws Exception {
        // 管理端创建账号时可能录入邮箱但不写 email_verified_at，公开站不额外要求预验证。
        account.setRole("EDITOR");
        account.setEmailVerifiedAt(null);

        sendCode();
        String code = readLastMailCode();
        mockMvc.perform(post("/web/login/email-code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"" + code + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.role").value("EDITOR"))
                .andExpect(jsonPath("$.data.token").exists());
        verify(mapper, never()).update(any(UserAccount.class), any());
        verify(mapper, never()).insert(any(UserAccount.class));
    }

    @Test
    void shouldRejectExpiredCode() throws Exception {
        sendCode();
        String code = readLastMailCode();
        digests.clear();

        assertWebLoginRejected(code);
    }

    @Test
    void shouldNotConsumeCodeAfterAccountBecomesIneligible() throws Exception {
        sendCode();
        String code = readLastMailCode();
        account.setEnabled(false);

        assertWebLoginRejected(code);
        assertEquals(1, digests.size());
    }

    @Test
    void shouldIsolateManagementLoginCodeFromPublicLogin() throws Exception {
        emailVerificationService.sendCode(2L, 7L, "LOGIN", EMAIL);
        String code = readLastMailCode();

        assertWebLoginRejected(code);
    }

    @Test
    void shouldIsolatePublicLoginCodeFromManagementLogin() throws Exception {
        account.setRole("EDITOR");
        emailVerificationService.sendCode(2L, 7L, "WEB_LOGIN", EMAIL);
        String code = readLastMailCode();

        mockMvc.perform(post("/admin/login/email-code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"" + code + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("验证码错误或已过期，请重新获取"))
                .andExpect(jsonPath("$.data.token").doesNotExist());
    }

    @Test
    void shouldKeepManagementLoginRejectingNormalUser() throws Exception {
        mockMvc.perform(post("/admin/login/email-password").contentType(MediaType.APPLICATION_JSON)
                        .content(PASSWORD_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("此账号无管理端登录权限"))
                .andExpect(jsonPath("$.data.token").doesNotExist());
    }

    @Test
    void shouldNotCreateAccountForUnknownEmail() throws Exception {
        String unknownBody = "{\"email\":\"Nobody@Example.com\"}";
        mockMvc.perform(post("/web/login/email-code/send").contentType(MediaType.APPLICATION_JSON).content(unknownBody))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200));
        mockMvc.perform(post("/web/login/email-code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"Nobody@Example.com\",\"verificationCode\":\"123456\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("验证码错误或已过期，请重新获取"));
        verify(mapper, never()).insert(any(UserAccount.class));
        verifyNoInteractions(redis, mailSender);
    }

    @Test
    void shouldRequireCodeForLoginButNotForSending() throws Exception {
        mockMvc.perform(post("/web/login/email-code").contentType(MediaType.APPLICATION_JSON).content(SEND_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("登录验证码不能为空"));
        verifyNoInteractions(mapper, redis, mailSender);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"email\":\"invalid\"}",
            "{\"email\":\"" + EMAIL + "\",\"password\":\"\"}",
            "{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"12345\"}",
            "{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"１２３４５６\"}"})
    void shouldValidateRequestBeforeReadingAccount(String body) throws Exception {
        mockMvc.perform(post("/web/login/email-password").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500));
        verifyNoInteractions(mapper, redis, mailSender);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/web/login/email-password", "/web/login/email-code", "/web/login/email-code/send"})
    void shouldNotPermitAnonymousGetRequests(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
    }

    @Test
    void shouldNotPermitUnlistedWebLoginPaths() throws Exception {
        mockMvc.perform(post("/web/login/other")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/web/login/email-password/extra")).andExpect(status().isUnauthorized());
    }

    @Test
    void shouldKeepPublicCatalogAnonymous() throws Exception {
        // 目录接口仍然匿名可读，且只有 GET 被放行。
        mockMvc.perform(get("/web/anime/page")).andExpect(status().isOk());
        mockMvc.perform(post("/web/anime/page")).andExpect(status().isUnauthorized());
    }

    @Test
    void shouldPropagateCooldownWithoutSendingMail() throws Exception {
        doReturn(0L).when(redis).execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString());

        mockMvc.perform(post("/web/login/email-code/send").contentType(MediaType.APPLICATION_JSON).content(SEND_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("验证码发送过于频繁，请 60 秒后重试"));
        verifyNoInteractions(mailSender);
    }

    @Test
    void shouldFailClosedWhenRedisUnavailable() throws Exception {
        doThrow(new DataAccessResourceFailureException("offline")).when(redis)
                .execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString());

        mockMvc.perform(post("/web/login/email-code/send").contentType(MediaType.APPLICATION_JSON).content(SEND_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("验证码服务暂不可用，请稍后重试"));
        verifyNoInteractions(mailSender);
    }

    @Test
    void shouldReportMailFailureWithoutLeavingCode() throws Exception {
        doThrow(new MailSendException("offline")).when(mailSender).send(any(SimpleMailMessage.class));

        mockMvc.perform(post("/web/login/email-code/send").contentType(MediaType.APPLICATION_JSON).content(SEND_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("验证码邮件发送失败，请稍后重试"));
        assertTrue(digests.isEmpty());
    }

    /** 使用共享签名密钥构造旧版公开站令牌：管理端受众、USER 角色。 */
    private String createLegacyToken(String role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("acgbox-admin")
                .audience(List.of("acgbox-admin"))
                .subject(account.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .claim("role", role)
                .claim("token_version", account.getTokenVersion())
                .build();
        return jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private String readToken(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data.token");
    }

    private void sendCode() throws Exception {
        mockMvc.perform(post("/web/login/email-code/send").contentType(MediaType.APPLICATION_JSON).content(SEND_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.token").doesNotExist());
    }

    private SimpleMailMessage readLastMail() {
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, atLeastOnce()).send(captor.capture());
        return captor.getAllValues().getLast();
    }

    private String readLastMailCode() {
        Matcher matcher = Pattern.compile("验证码为：([0-9]{6})").matcher(readLastMail().getText());
        assertTrue(matcher.find());
        return matcher.group(1);
    }

    private void assertWebLoginRejected(String code) throws Exception {
        mockMvc.perform(post("/web/login/email-code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"" + code + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("验证码错误或已过期，请重新获取"))
                .andExpect(jsonPath("$.data.token").doesNotExist());
    }

    @TestConfiguration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, JwtConfig.class, WebLoginController.class, WebLoginServiceImpl.class,
            LoginController.class, LoginServiceImpl.class, JwtServiceImpl.class,
            EmailVerificationServiceImpl.class, GlobalExceptionHandler.class,
            PublicCatalogController.class, TestController.class})
    static class TestConfig {
    }

    /**
     * 仅在本测试上下文注册的管理端接口，用于验证公开站令牌的权限边界。
     */
    @TestComponent
    @RestController
    static class TestController {

        @GetMapping({"/web-login-test/admin", "/admin/users/web-login-test"})
        public String adminContent() {
            return "ok";
        }
    }
}
