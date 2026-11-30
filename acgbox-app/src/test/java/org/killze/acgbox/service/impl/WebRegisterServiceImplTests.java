package org.killze.acgbox.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.killze.acgbox.dto.web.WebRegisterDTO;
import org.killze.acgbox.dto.web.WebRegisterEmailCodeDTO;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.killze.acgbox.service.EmailVerificationService;
import org.killze.acgbox.service.JwtService;
import org.killze.acgbox.vo.user.LoginVO;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 公开站邮箱注册服务测试：账号创建顺序、唯一冲突处理与失败路径。
 */
class WebRegisterServiceImplTests {

    private static final String PASSWORD = "Register-Pass-1";

    private WebRegisterServiceImpl registerService;
    private UserAccountMapper userAccountMapper;
    private JwtService jwtService;
    private EmailVerificationService emailVerificationService;
    private RegisterAccountWriter registerAccountWriter;
    private UserAccount createdAccount;
    private WebRegisterDTO registerDTO;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), UserAccount.class
        );
        userAccountMapper = mock(UserAccountMapper.class);
        jwtService = mock(JwtService.class);
        emailVerificationService = mock(EmailVerificationService.class);
        registerAccountWriter = mock(RegisterAccountWriter.class);
        BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
        registerService = new WebRegisterServiceImpl();
        ReflectionTestUtils.setField(registerService, "userAccountMapper", userAccountMapper);
        ReflectionTestUtils.setField(registerService, "passwordEncoder", passwordEncoder);
        ReflectionTestUtils.setField(registerService, "jwtService", jwtService);
        ReflectionTestUtils.setField(registerService, "emailVerificationService", emailVerificationService);
        ReflectionTestUtils.setField(registerService, "registerAccountWriter", registerAccountWriter);
        ReflectionTestUtils.setField(registerService, "expiration", 7200L);

        createdAccount = UserAccount.builder()
                .id(11L)
                .username("box_0011")
                .email("New@Example.com")
                .passwordHash("hash")
                .role("USER")
                .enabled(true)
                .tokenVersion(0L)
                .build();
        when(userAccountMapper.exists(any())).thenReturn(false);
        when(registerAccountWriter.createAccount(anyString(), anyString())).thenReturn(createdAccount);
        when(jwtService.createWebToken(any())).thenReturn("web-token");

        registerDTO = new WebRegisterDTO();
        registerDTO.setEmail(" New@Example.com ");
        registerDTO.setVerificationCode("123456");
        registerDTO.setPassword(PASSWORD);
    }

    @Test
    void shouldSendRegisterCodeWithTrimmedEmailAndSource() {
        WebRegisterEmailCodeDTO dto = new WebRegisterEmailCodeDTO();
        dto.setEmail(" New@Example.com ");

        registerService.sendEmailCode(dto, "203.0.113.9");

        verify(emailVerificationService).sendRegisterCode("New@Example.com", "203.0.113.9");
        verifyNoInteractions(userAccountMapper, registerAccountWriter, jwtService);
    }

    @Test
    void shouldCheckExistingEmailByExactTrimmedValue() {
        when(userAccountMapper.exists(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<UserAccount> query = invocation.getArgument(0);
            assertFalse(query.getSqlSegment().contains("lower(email)"));
            assertEquals("Case-Test@example.com", query.getParamNameValuePairs().get("MPGENVAL1"));
            return false;
        });
        registerDTO.setEmail(" Case-Test@example.com ");

        registerService.register(registerDTO);

        verify(registerAccountWriter).createAccount(eq("Case-Test@example.com"), anyString());
    }

    @Test
    void shouldRegisterNewUserAndReturnWebLogin() {
        LoginVO loginVO = registerService.register(registerDTO);

        assertEquals(11L, loginVO.getId());
        assertEquals("box_0011", loginVO.getUsername());
        assertEquals("USER", loginVO.getRole());
        assertEquals("web-token", loginVO.getToken());
        assertEquals(7200L, loginVO.getExpiresIn());

        ArgumentCaptor<String> passwordHash = ArgumentCaptor.forClass(String.class);
        verify(registerAccountWriter).createAccount(eq("New@Example.com"), passwordHash.capture());
        assertTrue(passwordHash.getValue().startsWith("$2a$04$") || passwordHash.getValue().startsWith("$2b$04$"));

        // 验证码先消费，账号写入成功后才签发令牌。
        InOrder order = inOrder(emailVerificationService, registerAccountWriter, jwtService);
        order.verify(emailVerificationService).verifyAndConsumeRegisterCode("New@Example.com", "123456");
        order.verify(registerAccountWriter).createAccount(eq("New@Example.com"), anyString());
        order.verify(jwtService).createWebToken(createdAccount);
    }

    @Test
    void shouldRejectExistingEmailWithoutConsumingCode() {
        when(userAccountMapper.exists(any())).thenReturn(true);

        BusinessException exception = assertThrows(
                BusinessException.class, () -> registerService.register(registerDTO)
        );

        assertEquals("该邮箱已注册，请直接登录", exception.getMessage());
        verify(emailVerificationService).rejectWebCode("WEB_REGISTER", "New@Example.com");
        verifyNoInteractions(registerAccountWriter, jwtService);
    }

    @Test
    void shouldRejectOversizedPasswordBeforeCheckingEmail() {
        registerDTO.setPassword("a".repeat(73));

        BusinessException exception = assertThrows(
                BusinessException.class, () -> registerService.register(registerDTO)
        );

        assertEquals("密码不能超过 72 个 UTF-8 字节", exception.getMessage());
        verifyNoInteractions(userAccountMapper, emailVerificationService, registerAccountWriter, jwtService);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void shouldRejectBlankPasswordBeforeCheckingEmail(String password) {
        registerDTO.setPassword(password);

        BusinessException exception = assertThrows(
                BusinessException.class, () -> registerService.register(registerDTO)
        );

        assertEquals("密码不能为空", exception.getMessage());
        verifyNoInteractions(userAccountMapper, emailVerificationService, registerAccountWriter, jwtService);
    }

    @Test
    void shouldNotCreateAccountWhenCodeVerificationFails() {
        doThrow(new BusinessException("验证码错误或已过期，请重新获取")).when(emailVerificationService)
                .verifyAndConsumeRegisterCode(anyString(), anyString());

        BusinessException exception = assertThrows(
                BusinessException.class, () -> registerService.register(registerDTO)
        );

        assertEquals("验证码错误或已过期，请重新获取", exception.getMessage());
        verifyNoInteractions(registerAccountWriter, jwtService);
    }

    @Test
    void shouldRetryNextIdWhenHistoricalUsernameOccupiesDerivedName() {
        when(registerAccountWriter.createAccount(anyString(), anyString()))
                .thenThrow(new DuplicateKeyException(
                        "duplicate key value violates unique constraint \"uk_user_account_username_lower\""))
                .thenReturn(createdAccount);

        LoginVO loginVO = registerService.register(registerDTO);

        assertEquals("box_0011", loginVO.getUsername());
        verify(registerAccountWriter, times(2)).createAccount(anyString(), anyString());
        verify(emailVerificationService).verifyAndConsumeRegisterCode("New@Example.com", "123456");
    }

    @Test
    void shouldMapEmailUniqueConflictToLoginHint() {
        when(registerAccountWriter.createAccount(anyString(), anyString()))
                .thenThrow(new DuplicateKeyException(
                        "duplicate key value violates unique constraint \"uk_user_account_email_lower\""));

        BusinessException exception = assertThrows(
                BusinessException.class, () -> registerService.register(registerDTO)
        );

        assertEquals("该邮箱已注册，请直接登录", exception.getMessage());
        verifyNoInteractions(jwtService);
    }

    @Test
    void shouldStopAfterBoundedUsernameRetries() {
        when(registerAccountWriter.createAccount(anyString(), anyString()))
                .thenThrow(new DuplicateKeyException(
                        "duplicate key value violates unique constraint \"uk_user_account_username_lower\""));

        BusinessException exception = assertThrows(
                BusinessException.class, () -> registerService.register(registerDTO)
        );

        assertEquals("注册暂时不可用，请稍后重试", exception.getMessage());
        verify(registerAccountWriter, times(5)).createAccount(anyString(), anyString());
        verify(jwtService, never()).createWebToken(any());
    }

    @Test
    void shouldFailGenericallyOnUnknownUniqueConflict() {
        when(registerAccountWriter.createAccount(anyString(), anyString()))
                .thenThrow(new DuplicateKeyException("duplicate key value violates unique constraint \"other_key\""));

        BusinessException exception = assertThrows(
                BusinessException.class, () -> registerService.register(registerDTO)
        );

        assertEquals("注册暂时不可用，请稍后重试", exception.getMessage());
        verify(registerAccountWriter, times(1)).createAccount(anyString(), anyString());
    }
}
