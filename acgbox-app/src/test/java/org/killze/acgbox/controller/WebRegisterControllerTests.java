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
import org.killze.acgbox.service.EmailVerificationService;
import org.killze.acgbox.service.impl.JwtServiceImpl;
import org.killze.acgbox.service.impl.LoginServiceImpl;
import org.killze.acgbox.service.impl.RegisterAccountWriter;
import org.killze.acgbox.service.impl.WebLoginServiceImpl;
import org.killze.acgbox.service.impl.WebRegisterServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 公开站注册入口与安全链测试。
 *
 * 使用真实 Spring Security 和 JWT 组件；数据库写入、验证码服务和邮件使用模拟对象。
 */
@SpringJUnitWebConfig(WebRegisterControllerTests.TestConfig.class)
@TestPropertySource(properties = {
        "jwt.secret=MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=",
        "jwt.issuer=acgbox-admin",
        "jwt.audience=acgbox-admin",
        "jwt.web-audience=acgbox-web",
        "jwt.expiration=7200",
        "account-email.enabled=true",
        "account-email.from=noreply@example.com"
})
class WebRegisterControllerTests {

    private static final String SECRET = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";
    private static final String EMAIL = "Reader@Example.com";
    private static final String REGISTER_BODY = registerBody(EMAIL);

    @Autowired
    private WebApplicationContext context;

    /** 管理端解码器，只接受 jwt.audience。 */
    @Autowired
    private JwtDecoder jwtDecoder;

    @MockitoBean
    private UserAccountMapper userAccountMapper;

    @MockitoBean
    private RegisterAccountWriter registerAccountWriter;

    @MockitoBean
    private EmailVerificationService emailVerificationService;

    @MockitoBean
    private org.springframework.data.redis.core.StringRedisTemplate redis;

    private MockMvc mockMvc;
    private UserAccount registeredAccount;
    private JwtDecoder claimsDecoder;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), UserAccount.class);
        registeredAccount = UserAccount.builder()
                .id(11L).username("box_0011").email(EMAIL).passwordHash("hash")
                .role("USER").enabled(true).tokenVersion(0L).build();
        when(userAccountMapper.exists(any())).thenReturn(false);
        when(registerAccountWriter.createAccount(anyString(), anyString())).thenReturn(registeredAccount);
        claimsDecoder = NimbusJwtDecoder.withSecretKey(new JwtConfig().secretKey(SECRET))
                .macAlgorithm(MacAlgorithm.HS256).build();
        mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void shouldSendRegisterCodeAnonymouslyWithServerRemoteAddress() throws Exception {
        mockMvc.perform(post("/web/register/email-code/send")
                        .with(request -> {
                            request.setRemoteAddr("203.0.113.9");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + EMAIL + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data").doesNotExist());

        verify(emailVerificationService).sendRegisterCode(EMAIL, "203.0.113.9");
        verifyNoInteractions(registerAccountWriter);
    }

    @Test
    void shouldRegisterAnonymouslyAndReturnWebOnlyToken() throws Exception {
        MvcResult result = mockMvc.perform(post("/web/register")
                        .contentType(MediaType.APPLICATION_JSON).content(REGISTER_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(11))
                .andExpect(jsonPath("$.data.username").value("box_0011"))
                .andExpect(jsonPath("$.data.role").value("USER"))
                .andExpect(jsonPath("$.data.expiresIn").value(7200))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andReturn();

        String token = JsonPath.read(result.getResponse().getContentAsString(), "$.data.token");
        Jwt jwt = claimsDecoder.decode(token);
        assertEquals("11", jwt.getSubject());
        assertEquals("USER", jwt.getClaimAsString("role"));
        assertTrue(jwt.getAudience().contains("acgbox-web"));
        assertFalse(jwt.getAudience().contains("acgbox-admin"));

        // 注册签发的公开站令牌不能用于管理接口。
        assertThrows(JwtException.class, () -> jwtDecoder.decode(token));
        mockMvc.perform(get("/register-test/admin").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldTreatDifferentCaseEmailsAsSeparateAccountsAndRejectExactDuplicate() throws Exception {
        Set<String> registered = new HashSet<>();
        when(userAccountMapper.exists(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<UserAccount> query = invocation.getArgument(0);
            assertFalse(query.getSqlSegment().contains("lower(email)"));
            return registered.contains(query.getParamNameValuePairs().get("MPGENVAL1"));
        });
        when(registerAccountWriter.createAccount(anyString(), anyString())).thenAnswer(invocation -> {
            String email = invocation.getArgument(0);
            registered.add(email);
            return UserAccount.builder()
                    .id(11L).username("box_0011").email(email).passwordHash("hash")
                    .role("USER").enabled(true).tokenVersion(0L).build();
        });

        mockMvc.perform(post("/web/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("Case-Test@example.com")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.role").value("USER"));
        mockMvc.perform(post("/web/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("case-test@example.com")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.role").value("USER"));
        mockMvc.perform(post("/web/register").contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody("Case-Test@example.com")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("该邮箱已注册，请直接登录"));

        verify(registerAccountWriter).createAccount(eq("Case-Test@example.com"), anyString());
        verify(registerAccountWriter).createAccount(eq("case-test@example.com"), anyString());
    }

    @Test
    void shouldLoginWithEachCaseVariantAfterSeparateRegistration() throws Exception {
        Map<String, UserAccount> accounts = new HashMap<>();
        when(userAccountMapper.exists(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<UserAccount> query = invocation.getArgument(0);
            return accounts.containsKey(query.getParamNameValuePairs().get("MPGENVAL1"));
        });
        when(registerAccountWriter.createAccount(anyString(), anyString())).thenAnswer(invocation -> {
            String email = invocation.getArgument(0);
            UserAccount account = UserAccount.builder()
                    .id(11L + accounts.size()).username("box_0011").email(email)
                    .passwordHash(invocation.getArgument(1)).role("USER").enabled(true).tokenVersion(0L)
                    .build();
            accounts.put(email, account);
            return account;
        });
        when(userAccountMapper.selectOne(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<UserAccount> query = invocation.getArgument(0);
            if (query.getSqlSegment().contains("email =")) {
                return accounts.get(query.getParamNameValuePairs().get("MPGENVAL1"));
            }
            return null;
        });

        for (String email : List.of("Case-Test@example.com", "case-test@example.com")) {
            mockMvc.perform(post("/web/register").contentType(MediaType.APPLICATION_JSON)
                            .content(registerBody(email)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.role").value("USER"));
        }
        assertEquals(2, accounts.size());

        for (String email : List.of("Case-Test@example.com", "case-test@example.com")) {
            mockMvc.perform(post("/web/login/email-password").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\",\"password\":\"Register-Pass-1\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.role").value("USER"));
        }
    }

    @Test
    void shouldIgnoreClientSuppliedIdUsernameAndRole() throws Exception {
        String body = "{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"123456\","
                + "\"password\":\"Register-Pass-1\",\"id\":999,\"username\":\"hacker\",\"role\":\"ADMIN\"}";

        mockMvc.perform(post("/web/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(11))
                .andExpect(jsonPath("$.data.username").value("box_0011"))
                .andExpect(jsonPath("$.data.role").value("USER"));

        verify(registerAccountWriter).createAccount(eq(EMAIL), anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"email\":\"invalid\"}",
            "{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"12345\",\"password\":\"Register-Pass-1\"}",
            "{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"123456\",\"password\":\"\"}",
            "{\"email\":\"" + EMAIL + "\",\"verificationCode\":\"123456\"}"
    })
    void shouldValidateRequestBeforeTouchingService(String body) throws Exception {
        mockMvc.perform(post("/web/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(500));

        verifyNoInteractions(registerAccountWriter);
        verify(emailVerificationService, never()).verifyAndConsumeRegisterCode(anyString(), anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/web/register", "/web/register/email-code/send"})
    void shouldNotPermitAnonymousGetRequests(String path) throws Exception {
        mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
    }

    @Test
    void shouldNotPermitUnlistedRegisterPaths() throws Exception {
        mockMvc.perform(post("/web/register/other")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/web/register/email-code")).andExpect(status().isUnauthorized());
    }

    @TestConfiguration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, JwtConfig.class, WebRegisterController.class, WebRegisterServiceImpl.class,
            WebLoginController.class, WebLoginServiceImpl.class,
            org.killze.acgbox.config.WebCaptchaProperties.class, org.killze.acgbox.service.impl.WebCaptchaServiceImpl.class,
            org.killze.acgbox.service.impl.TianaiSliderCaptcha.class, org.killze.acgbox.service.impl.WebOtpSubmissionLimit.class,
            JwtServiceImpl.class, LoginController.class, LoginServiceImpl.class,
            GlobalExceptionHandler.class, TestController.class})
    static class TestConfig {
    }

    private static String registerBody(String email) {
        return "{\"email\":\"" + email + "\",\"verificationCode\":\"123456\",\"password\":\"Register-Pass-1\"}";
    }

    /**
     * 仅在本测试上下文注册的管理端接口，用于验证注册令牌的权限边界。
     */
    @TestComponent
    @RestController
    static class TestController {

        @GetMapping("/register-test/admin")
        public String adminContent() {
            return "ok";
        }
    }
}
