package org.killze.acgbox.controller;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.jayway.jsonpath.JsonPath;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.killze.acgbox.config.JwtConfig;
import org.killze.acgbox.config.SecurityConfig;
import org.killze.acgbox.config.WebCaptchaProperties;
import org.killze.acgbox.config.WebOtpSubmissionConfig;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.exception.GlobalExceptionHandler;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.killze.acgbox.service.impl.EmailVerificationServiceImpl;
import org.killze.acgbox.service.impl.JwtServiceImpl;
import org.killze.acgbox.service.impl.LoginServiceImpl;
import org.killze.acgbox.service.impl.WebLoginServiceImpl;
import org.killze.acgbox.service.impl.WebRegisterServiceImpl;
import org.killze.acgbox.service.impl.RegisterAccountWriter;
import org.killze.acgbox.service.impl.TianaiSliderCaptcha;
import org.killze.acgbox.service.WebCaptchaService;
import org.killze.acgbox.service.impl.WebOtpSubmissionLimit;
import org.killze.acgbox.web.controller.PublicCatalogController;
import org.killze.acgbox.web.service.PublicCatalogService;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.Duration;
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
import static org.mockito.Mockito.clearInvocations;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 公开站邮箱密码与邮箱验证码登录、公开站与管理端 JWT 隔离测试。
 *
 * 使用真实 Spring Security 过滤器链；滑块专项可使用隔离 Redis，邮件和数据库始终模拟。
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
    private static final JsonMapper CAPTCHA_JSON = JsonMapper.builder().build();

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

    @Autowired
    private WebCaptchaProperties captchaProperties;

    @Autowired
    private WebCaptchaService captchaService;

    @Autowired
    private WebOtpSubmissionLimit submissionLimit;

    private LettuceConnectionFactory captchaRedisFactory;
    private StringRedisTemplate captchaRedis;

    @MockitoBean
    private RegisterAccountWriter registerAccountWriter;

    @MockitoBean
    private JavaMailSender mailSender;

    @MockitoBean
    private PublicCatalogService publicCatalogService;

    private MockMvc mockMvc;
    private UserAccount account;
    private Map<String, String> digests;
    private Map<String, Integer> codeAttempts;
    private Map<String, Window> windows;
    private long seconds;

    /** 模拟时钟使窗口恢复无需实际等待。 */
    private record Window(int count, long end) { }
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
        codeAttempts = new HashMap<>();
        windows = new HashMap<>();
        seconds = 0;
        // 模拟摘要的存取及单次消费，不实际运行 Lua 或访问 Redis。
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenAnswer(invocation -> {
                    List<String> keys = invocation.getArgument(1);
                    String digest = invocation.getArgument(2);
                    if (keys.size() == 3) {
                        digests.put(keys.get(2), digest);
                        codeAttempts.remove(keys.get(2));
                        return 1L;
                    }
                    if (!Objects.equals(digests.get(keys.getFirst()), digest)) {
                        return 0L;
                    }
                    digests.remove(keys.getFirst());
                    return 1L;
                });
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    List<String> keys = invocation.getArgument(1);
                    return countAttempt(keys.getFirst(), Integer.parseInt(invocation.getArgument(2)),
                            Long.parseLong(invocation.getArgument(3)));
                });
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString(), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    List<String> keys = invocation.getArgument(1);
                    String failureKey = keys.getFirst();
                    int limit = Integer.parseInt(invocation.getArgument(3));
                    long window = Long.parseLong(invocation.getArgument(4));
                    Window active = windows.get(failureKey);
                    if (active != null && active.end() > seconds && active.count() >= limit) return 1L + active.end() - seconds;
                    if (keys.size() == 2) {
                        String codeKey = keys.get(1);
                        String digest = invocation.getArgument(2);
                        if (Objects.equals(digests.get(codeKey), digest)) {
                            digests.remove(codeKey);
                            windows.remove(failureKey);
                            return 1L;
                        }
                        if (digests.containsKey(codeKey) && codeAttempts.merge(codeKey, 1, Integer::sum) >= 5) {
                            digests.remove(codeKey);
                        }
                    }
                    return countAttempt(failureKey, limit, window);
                });
        ReflectionTestUtils.setField(emailVerificationService, "enabled", true);
        claimsDecoder = NimbusJwtDecoder.withSecretKey(new JwtConfig().secretKey(SECRET))
                .macAlgorithm(MacAlgorithm.HS256).build();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    /** 模拟固定窗口，超额后不更新截止时间。 */
    private long countAttempt(String key, int limit, long duration) {
        Window active = windows.get(key);
        if (active == null || active.end() <= seconds) active = new Window(0, seconds + duration);
        if (active.count() >= limit) return active.end() - seconds;
        windows.put(key, new Window(active.count() + 1, active.end()));
        return 0L;
    }

    @AfterEach
    void disableCaptcha() {
        captchaProperties.setEnabled(false);
        if (captchaRedisFactory != null) {
            ReflectionTestUtils.setField(captchaService, "redis", redis);
            ReflectionTestUtils.setField(submissionLimit, "redis", redis);
            captchaRedisFactory.destroy();
        }
    }

    /** 只连接本次手动启动并明确指定端口的隔离 Redis；账号和发信继续模拟。 */
    private void enableCaptchaWithIsolatedRedis() throws Exception {
        int port = Integer.parseInt(System.getenv("ACGBOX_TEST_CAPTCHA_REDIS_PORT"));
        captchaRedisFactory = new LettuceConnectionFactory("127.0.0.1", port);
        captchaRedisFactory.afterPropertiesSet();
        captchaRedis = new StringRedisTemplate(captchaRedisFactory);
        // 隔离 Redis 可能被复用，只清理本测试会用到的两个虚构邮箱状态。
        for (String email : List.of(EMAIL, "reader@Example.com")) {
            for (String scope : List.of("password", "email-code", "register-code")) {
                String state = captchaKey(scope, email);
                captchaRedis.delete(List.of(state, state + ":lease"));
            }
        }
        ReflectionTestUtils.setField(captchaService, "redis", captchaRedis);
        ReflectionTestUtils.setField(submissionLimit, "redis", captchaRedis);
        captchaProperties.setEnabled(true);
        String address = "198.18." + java.util.concurrent.ThreadLocalRandom.current().nextInt(256)
                + "." + java.util.concurrent.ThreadLocalRandom.current().nextInt(256);
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity())
                .defaultRequest(get("/").with(request -> {
                    request.setRemoteAddr(address);
                    return request;
                })).build();
    }

    @Test
    void shouldExposeOnlyCaptchaEnabledFlagAndExactAnonymousPaths() throws Exception {
        mockMvc.perform(get("/web/auth/captcha-config")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false)).andExpect(jsonPath("$.data.sceneIds").doesNotExist());
        mockMvc.perform(get("/web/auth/captcha/challenge").param("scene", "loginCode"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(4603));
        mockMvc.perform(post("/web/auth/captcha/verify").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(4603));
        mockMvc.perform(post("/web/auth/captcha-config")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/web/auth/captcha/challenge")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/web/auth/captcha/verify")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/web/auth/captcha/verify/extra")).andExpect(status().isUnauthorized());
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "ACGBOX_TEST_CAPTCHA_REDIS_PORT", matches = "[0-9]+")
    void shouldProtectBothSendEndpointsAndAcceptDirectOtpSubmissions() throws Exception {
        enableCaptchaWithIsolatedRedis();
        mockMvc.perform(get("/web/auth/captcha-config")).andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.sceneIds").doesNotExist());
        String registerSend = "/web/register/email-code/send";
        String loginSend = "/web/login/email-code/send";
        // 只取图后取消，不触发邮件、密码查询或票据签发。
        challenge("registerCode");
        submit(registerSend, SEND_BODY, 4601);
        String registerTicket = ticket("registerCode");
        submit(loginSend, withTicket(SEND_BODY, registerTicket), 4602);
        submit(loginSend, withTicket(SEND_BODY, "invalid"), 4602);
        verifyNoInteractions(mailSender, mapper);
        submit(registerSend, withTicket(SEND_BODY, registerTicket), 200);
        String registerCode = readLastMailCode();
        when(registerAccountWriter.createAccount(anyString(), anyString())).thenReturn(account);
        submit("/web/register", "{\"email\":\"" + EMAIL + "\",\"password\":\"" + PASSWORD
                + "\",\"verificationCode\":\"" + registerCode + "\"}", 200);
        submit(registerSend, withTicket(SEND_BODY, registerTicket), 4602);

        submit(loginSend, withTicket(SEND_BODY, ticket("loginCode")), 200);
        String loginCode = readLastMailCode();
        submit("/web/login/email-code", otpBody(loginCode), 200);
        submit("/web/login/email-code", otpBody(loginCode), 500);
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "ACGBOX_TEST_CAPTCHA_REDIS_PORT", matches = "[0-9]+")
    void shouldRequireFreshPasswordTicketAfterFirstFailureAndClearItAfterSuccessOrExpiry() throws Exception {
        enableCaptchaWithIsolatedRedis();
        String path = "/web/login/email-password";
        submit(path, PASSWORD_BODY, 200);
        String wrong = PASSWORD_BODY.replace(PASSWORD, "wrong");
        mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(wrong))
                .andExpect(jsonPath("$.code").value(500)).andExpect(jsonPath("$.message").value("邮箱或密码错误"));
        clearInvocations(mapper);
        submit(path, PASSWORD_BODY, 4601);
        submit(path, withTicket(PASSWORD_BODY, ticket("loginCode")), 4602);
        verifyNoInteractions(mapper);
        String first = ticket("passwordRetry");
        submit(path, withTicket(wrong, first), 500);
        submit(path, withTicket(PASSWORD_BODY, first), 4602);
        submit(path, withTicket(PASSWORD_BODY, ticket("passwordRetry")), 200);
        submit(path, PASSWORD_BODY, 200);
        String unknown = PASSWORD_BODY.replace(EMAIL, "reader@Example.com");
        submit(path, unknown, 500);
        submit(path, unknown, 4601);
        submit(path, PASSWORD_BODY, 200);
        submit(path, wrong, 500);
        String state = captchaKey("password", EMAIL);
        assertTrue(captchaRedis.getExpire(state) >= 598);
        submit(path, withTicket(PASSWORD_BODY, "expired"), 4602);
        expireSoon(state);
        submit(path, PASSWORD_BODY, 200);
    }

    /** 验码失败先返回字段错误；下次点击才验票，发码票据无法代替提交票据。 */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @EnabledIfEnvironmentVariable(named = "ACGBOX_TEST_CAPTCHA_REDIS_PORT", matches = "[0-9]+")
    void shouldRequireSeparateSliderOnNextOtpSubmitAfterWrongCode(boolean registration) throws Exception {
        enableCaptchaWithIsolatedRedis();
        String submitPath = registration ? "/web/register" : "/web/login/email-code";
        String sendPath = registration ? "/web/register/email-code/send" : "/web/login/email-code/send";
        String sendScene = registration ? "registerCode" : "loginCode";
        String retryScene = registration ? "registerCodeRetry" : "loginCodeRetry";
        when(registerAccountWriter.createAccount(anyString(), anyString())).thenReturn(account);
        submit(sendPath, SEND_BODY, 4601);
        submit(sendPath, withTicket(SEND_BODY, ticket(sendScene)), 200);
        String code = readLastMailCode();
        String correct = registration ? withRegistrationPassword(otpBody(code)) : otpBody(code);
        String wrongCode = code.equals("000000") ? "000001" : "000000";
        String wrong = registration ? withRegistrationPassword(otpBody(wrongCode)) : otpBody(wrongCode);
        mockMvc.perform(post(submitPath).contentType(MediaType.APPLICATION_JSON).content(wrong))
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("验证码错误或已过期，请重新获取"));
        clearInvocations(mapper, registerAccountWriter);
        submit(submitPath, correct, 4601);
        submit(submitPath, withTicket(correct, ticket(sendScene)), 4602);
        verifyNoInteractions(mapper, registerAccountWriter);
        String usedTicket = ticket(retryScene);
        submit(submitPath, withTicket(wrong, usedTicket), 500);
        submit(submitPath, correct, 4601);
        submit(submitPath, withTicket(correct, usedTicket), 4602);
        submit(submitPath, withTicket(correct, ticket(retryScene)), 200);
        // 成功解除当前用途的挑战，再次提交旧验证码只报验证码错误，不直接要求滑块。
        submit(submitPath, correct, 500);
    }

    private String withRegistrationPassword(String body) {
        return body.substring(0, body.length() - 1) + ",\"password\":\"" + PASSWORD + "\"}";
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "ACGBOX_TEST_CAPTCHA_REDIS_PORT", matches = "[0-9]+")
    void shouldRejectExpiredInvalidAndConcurrentExchangesAndTicketConsumes() throws Exception {
        enableCaptchaWithIsolatedRedis();
        String invalid = challenge("registerCode").path("id").asText();
        submit("/web/auth/captcha/verify", "{\"id\":\"" + invalid + "\",\"data\":{}}", 4602);
        assertFalse(captchaRedis.hasKey(captchaKey("image", invalid)));

        var stale = challenge("registerCode");
        String expiredBody = trackBody(stale);
        expireSoon(captchaKey("image", stale.path("id").asText()));
        submit("/web/auth/captcha/verify", expiredBody, 4602);
        String expiredTicket = ticket("loginCode");
        assertTrue(captchaRedis.getExpire(captchaKey("local-ticket", expiredTicket)) >= 118);
        expireSoon(captchaKey("local-ticket", expiredTicket));
        submit("/web/login/email-code/send", withTicket(SEND_BODY, expiredTicket), 4602);

        var body = trackBody(challenge("registerCode"));
        var replies = race("/web/auth/captcha/verify", body);
        assertEquals(List.of(200, 4602), replies.stream().map(r -> r.path("code").asInt()).sorted().toList());
        String winningTicket = replies.stream().filter(r -> r.path("code").asInt() == 200).findFirst().orElseThrow()
                .path("data").path("captchaTicket").asText();
        var sends = race("/web/register/email-code/send", withTicket(SEND_BODY, winningTicket));
        assertEquals(List.of(200, 4602), sends.stream().map(r -> r.path("code").asInt()).sorted().toList());
        verify(mailSender).send(any(SimpleMailMessage.class));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "ACGBOX_TEST_CAPTCHA_REDIS_PORT", matches = "[0-9]+")
    void shouldShareRateLimitAcrossCaptchaEndpointsAndFailClosedWhenRedisUnavailable() throws Exception {
        enableCaptchaWithIsolatedRedis();
        for (int attempt = 0; attempt < 10; attempt++) {
            mockMvc.perform(get("/web/auth/captcha/challenge").param("scene", "invalid"))
                    .andExpect(jsonPath("$.code").value(4602));
            submit("/web/auth/captcha/verify", "{}", 4602);
        }
        mockMvc.perform(get("/web/auth/captcha/challenge").param("scene", "registerCode").header("X-Forwarded-For", "192.0.2.9"))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.data.retryAfterSeconds").isNumber());
        mockMvc.perform(post("/web/auth/captcha/verify").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isTooManyRequests());
        // 用连接失败替身触发不可用分支，不中断其他隔离用例。
        ReflectionTestUtils.setField(captchaService, "redis", redis);
        ReflectionTestUtils.setField(submissionLimit, "redis", redis);
        doThrow(new DataAccessResourceFailureException("isolated redis unavailable"))
                .when(redis).execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString(), anyString());
        doThrow(new DataAccessResourceFailureException("isolated redis unavailable"))
                .when(redis).execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString());
        mockMvc.perform(get("/web/auth/captcha/challenge").param("scene", "loginCode"))
                .andExpect(jsonPath("$.code").value(4603));
        submit("/web/login/email-code/send", withTicket(SEND_BODY, "A".repeat(43)), 4603);
        verifyNoInteractions(mailSender);
    }

    /** 通过匿名入口获取真实图片，并检查不会把答案交给前端。 */
    private JsonNode challenge(String scene) throws Exception {
        var response = mockMvc.perform(get("/web/auth/captcha/challenge").param("scene", scene))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.code").value(200)).andExpect(jsonPath("$.data.type").value("SLIDER"))
                .andExpect(jsonPath("$.data.percentage").doesNotExist()).andExpect(jsonPath("$.data.randomX").doesNotExist())
                .andReturn().getResponse();
        JsonNode data = CAPTCHA_JSON.readTree(response.getContentAsByteArray()).path("data");
        assertCaptchaImage(data, "backgroundImage");
        assertCaptchaImage(data, "templateImage");
        assertTrue(data.path("backgroundImageWidth").asInt() > data.path("templateImageWidth").asInt());
        return data;
    }

    /** 确认真实图片可解码，尺寸与前端收到的元数据一致。 */
    private void assertCaptchaImage(JsonNode data, String field) throws Exception {
        String image = data.path(field).asText();
        assertTrue(image.startsWith("data:image/"));
        byte[] bytes = java.util.Base64.getDecoder().decode(image.substring(image.indexOf(',') + 1));
        var decoded = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes));
        assertEquals(data.path(field + "Width").asInt(), decoded.getWidth());
        assertEquals(data.path(field + "Height").asInt(), decoded.getHeight());
    }

    /** 从隔离 Redis 内部读取本次生成的夹具答案，构造 SDK 原生的可重复验收输入。 */
    private String trackBody(JsonNode challenge) throws Exception {
        String id = challenge.path("id").asText();
        String key = captchaKey("image", id);
        assertTrue(captchaRedis.getExpire(key) >= 118);
        var state = CAPTCHA_JSON.readTree(captchaRedis.opsForValue().get(key));
        int width = challenge.path("backgroundImageWidth").asInt();
        double distance = state.path("answer").path("percentage").asDouble() * width;
        List<Map<String, Object>> points = new java.util.ArrayList<>();
        for (int i = 0; i < 20; i++) {
            points.add(Map.of("x", distance * i / 19, "y", i % 3, "t", i * 40,
                    "type", i == 0 ? "down" : i == 19 ? "up" : "move"));
        }
        return CAPTCHA_JSON.writeValueAsString(Map.of("id", id, "data", Map.of(
                "bgImageWidth", width, "bgImageHeight", challenge.path("backgroundImageHeight").asInt(),
                "templateImageWidth", challenge.path("templateImageWidth").asInt(),
                "templateImageHeight", challenge.path("templateImageHeight").asInt(), "left", 0, "top", 0,
                "startTime", 1000, "stopTime", 1760, "trackList", points)));
    }

    private String ticket(String scene) throws Exception {
        var response = mockMvc.perform(post("/web/auth/captcha/verify").contentType(MediaType.APPLICATION_JSON)
                        .content(trackBody(challenge(scene))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200)).andReturn().getResponse();
        return CAPTCHA_JSON.readTree(response.getContentAsByteArray()).path("data").path("captchaTicket").asText();
    }

    private List<JsonNode> race(String path, String body) throws Exception {
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var start = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.Callable<JsonNode> request = () -> {
                start.await();
                var response = mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isOk()).andReturn().getResponse();
                return CAPTCHA_JSON.readTree(response.getContentAsByteArray());
            };
            var first = executor.submit(request);
            var second = executor.submit(request);
            start.countDown();
            return List.of(first.get(10, java.util.concurrent.TimeUnit.SECONDS),
                    second.get(10, java.util.concurrent.TimeUnit.SECONDS));
        }
    }

    private String captchaKey(String kind, String id) throws Exception {
        return "acgbox:web-auth:captcha:" + kind + ":" + java.util.HexFormat.of().formatHex(
                java.security.MessageDigest.getInstance("SHA-256").digest(id.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private void expireSoon(String key) throws Exception {
        assertTrue(captchaRedis.expire(key, Duration.ofMillis(1)));
        for (int attempt = 0; attempt < 20 && captchaRedis.hasKey(key); attempt++) Thread.sleep(10);
        assertFalse(captchaRedis.hasKey(key));
    }

    private String withTicket(String body, String ticket) {
        return body.substring(0, body.length() - 1) + ",\"captchaTicket\":\"" + ticket + "\"}";
    }

    @Test
    void shouldShareOtpSourceLimitBeforeBodyParsingAndRecoverAfterWindow() throws Exception {
        for (int attempt = 0; attempt < 20; attempt++) {
            String path = attempt % 2 == 0 ? "/web/register" : "/web/login/email-code";
            mockMvc.perform(post(path).header("X-Forwarded-For", "203.0.113." + attempt)
                    .contentType(MediaType.APPLICATION_JSON).content(attempt % 2 == 0 ? "{" : "{}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500));
        }
        verifyNoInteractions(mapper);
        expectOtpLimit("/web/login/email-code", otpBody("123456"), 60);
        seconds = 55;
        expectOtpLimit("/web/register", "{}", 5);
        seconds = 60;
        submit("/web/login/email-code", "{}", 500);
    }

    @Test
    void shouldPreserveEmailFailureWindowAcrossResendAndSingleCodeLimit() throws Exception {
        String submit = "/web/login/email-code";
        String send = submit + "/send";
        submit(send, SEND_BODY, 200);
        String code = readLastMailCode();
        for (int attempt = 0; attempt < 5; attempt++) {
            submit(submit, otpBody(code.equals("000000") ? "000001" : "000000"), 500);
        }
        submit(submit, otpBody(code), 500);
        seconds = 60;
        submit(send, SEND_BODY, 200);
        code = readLastMailCode();
        for (int attempt = 0; attempt < 4; attempt++) submit(submit, SEND_BODY, 500);
        expectOtpLimit(submit, otpBody(code), 540);
        submit(submit, SEND_BODY.replace(EMAIL, "reader@Example.com"), 500);
        submit("/web/register", "{\"email\":\"" + EMAIL + "\",\"password\":\"some-password\"}", 500);
        seconds = 600;
        submit(send, SEND_BODY, 200);
        code = readLastMailCode();
        submit(submit, otpBody(code), 200);
        submit(submit, otpBody(code), 500);
    }

    private String otpBody(String code) {
        return "{\"email\":\" " + EMAIL + " \",\"verificationCode\":\"" + code + "\"}";
    }

    private void submit(String path, String body, int code) throws Exception {
        mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(code));
    }

    private void expectOtpLimit(String path, String body, int seconds) throws Exception {
        mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value(429))
                .andExpect(jsonPath("$.message").value("操作过于频繁，请稍后再试"))
                .andExpect(jsonPath("$.data.retryAfterSeconds").value(seconds));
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
        verifyNoInteractions(mailSender);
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
        verifyNoInteractions(mailSender);
    }

    @Test
    void shouldRequireCodeForLoginButNotForSending() throws Exception {
        mockMvc.perform(post("/web/login/email-code").contentType(MediaType.APPLICATION_JSON).content(SEND_BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("登录验证码不能为空"));
        verifyNoInteractions(mapper, mailSender);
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
            WebRegisterController.class, WebRegisterServiceImpl.class, WebCaptchaController.class,
            WebCaptchaProperties.class, org.killze.acgbox.service.impl.WebCaptchaServiceImpl.class, TianaiSliderCaptcha.class,
            WebOtpSubmissionConfig.class, WebOtpSubmissionLimit.class,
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
