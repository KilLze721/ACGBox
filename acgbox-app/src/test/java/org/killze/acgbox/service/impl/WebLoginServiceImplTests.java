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
import org.killze.acgbox.dto.web.WebLoginEmailCodeDTO;
import org.killze.acgbox.dto.web.WebLoginEmailPasswordDTO;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.killze.acgbox.service.EmailVerificationService;
import org.killze.acgbox.service.JwtService;
import org.killze.acgbox.vo.user.LoginVO;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 公开站邮箱密码与邮箱验证码登录服务测试。
 */
class WebLoginServiceImplTests {

    private static final String PASSWORD = "Reader-Pass-1";

    private WebLoginServiceImpl webLoginService;
    private UserAccountMapper userAccountMapper;
    private JwtService jwtService;
    private EmailVerificationService emailVerificationService;
    private UserAccount userAccount;
    private WebLoginEmailPasswordDTO passwordLoginDTO;
    private WebLoginEmailCodeDTO emailCodeLoginDTO;

    @BeforeEach
    void setUp() {
        // 初始化实体映射，供 Lambda 查询解析字段名称。
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), UserAccount.class
        );
        userAccountMapper = mock(UserAccountMapper.class);
        jwtService = mock(JwtService.class);
        emailVerificationService = mock(EmailVerificationService.class);
        BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
        webLoginService = new WebLoginServiceImpl();
        ReflectionTestUtils.setField(webLoginService, "userAccountMapper", userAccountMapper);
        ReflectionTestUtils.setField(webLoginService, "passwordEncoder", passwordEncoder);
        ReflectionTestUtils.setField(webLoginService, "jwtService", jwtService);
        ReflectionTestUtils.setField(webLoginService, "emailVerificationService", emailVerificationService);
        ReflectionTestUtils.setField(webLoginService, "expiration", 7200L);

        userAccount = UserAccount.builder()
                .id(2L)
                .username("Reader")
                .email("Reader@Example.com")
                .passwordHash(passwordEncoder.encode(PASSWORD))
                .role("USER")
                .enabled(true)
                .tokenVersion(7L)
                .build();
        when(userAccountMapper.selectOne(any())).thenReturn(userAccount);
        when(jwtService.createWebToken(userAccount)).thenReturn("web-token");

        passwordLoginDTO = new WebLoginEmailPasswordDTO();
        passwordLoginDTO.setEmail("Reader@Example.com");
        passwordLoginDTO.setPassword(PASSWORD);

        emailCodeLoginDTO = new WebLoginEmailCodeDTO();
        emailCodeLoginDTO.setEmail("Reader@Example.com");
        emailCodeLoginDTO.setVerificationCode("123456");
    }

    @Test
    void shouldLoginWithTrimmedAndCaseSensitiveEmail() {
        passwordLoginDTO.setEmail("  Reader@Example.com  ");
        when(userAccountMapper.selectOne(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<UserAccount> query = invocation.getArgument(0);
            assertTrue(query.getSqlSegment().contains("email ="));
            assertEquals("Reader@Example.com", query.getParamNameValuePairs().get("MPGENVAL1"));
            return userAccount;
        });

        LoginVO loginVO = webLoginService.loginByEmailPassword(passwordLoginDTO);

        assertEquals(2L, loginVO.getId());
        assertEquals("Reader", loginVO.getUsername());
        assertEquals("USER", loginVO.getRole());
        assertEquals("web-token", loginVO.getToken());
        assertEquals(7200L, loginVO.getExpiresIn());
        verify(jwtService).createWebToken(userAccount);
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "EDITOR", "ADMIN"})
    void shouldLoginEachSupportedRoleWithPassword(String role) {
        userAccount.setRole(role);

        LoginVO loginVO = webLoginService.loginByEmailPassword(passwordLoginDTO);

        assertEquals(role, loginVO.getRole());
        assertEquals("web-token", loginVO.getToken());
        verify(jwtService).createWebToken(userAccount);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN@Example.com", "reader@example.com", "Reader@example.com"})
    void shouldRejectEmailWithDifferentCase(String email) {
        passwordLoginDTO.setEmail(email);
        when(userAccountMapper.selectOne(any())).thenAnswer(invocation -> {
            LambdaQueryWrapper<UserAccount> query = invocation.getArgument(0);
            return userAccount.getEmail().equals(query.getParamNameValuePairs().get("MPGENVAL1"))
                    ? userAccount : null;
        });

        BusinessException exception = assertThrows(
                BusinessException.class, () -> webLoginService.loginByEmailPassword(passwordLoginDTO)
        );

        assertEquals("邮箱或密码错误", exception.getMessage());
        verifyNoInteractions(jwtService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"wrong", "Reader-Pass-1 ", " Reader-Pass-1", "reader-pass-1"})
    void shouldRejectWrongPasswordWithoutTrimmingOrLowercasing(String password) {
        passwordLoginDTO.setPassword(password);

        BusinessException exception = assertThrows(
                BusinessException.class, () -> webLoginService.loginByEmailPassword(passwordLoginDTO)
        );

        assertEquals("邮箱或密码错误", exception.getMessage());
        verifyNoInteractions(jwtService);
    }

    @Test
    void shouldRejectUnknownEmailWithGenericMessage() {
        when(userAccountMapper.selectOne(any())).thenReturn(null);

        BusinessException exception = assertThrows(
                BusinessException.class, () -> webLoginService.loginByEmailPassword(passwordLoginDTO)
        );

        assertEquals("邮箱或密码错误", exception.getMessage());
        verifyNoInteractions(jwtService);
    }

    @Test
    void shouldRejectDisabledAccountWithGenericMessageForBothMethods() {
        userAccount.setEnabled(false);

        BusinessException passwordException = assertThrows(
                BusinessException.class, () -> webLoginService.loginByEmailPassword(passwordLoginDTO)
        );
        BusinessException codeException = assertThrows(
                BusinessException.class, () -> webLoginService.loginByEmailCode(emailCodeLoginDTO)
        );

        assertEquals("邮箱或密码错误", passwordException.getMessage());
        assertEquals("验证码错误或已过期，请重新获取", codeException.getMessage());
        verify(emailVerificationService).rejectWebCode("WEB_LOGIN", "Reader@Example.com");
        verifyNoInteractions(jwtService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GUEST", "user", "ROOT"})
    void shouldRejectUnsupportedRoleWithGenericMessage(String role) {
        userAccount.setRole(role);

        BusinessException exception = assertThrows(
                BusinessException.class, () -> webLoginService.loginByEmailPassword(passwordLoginDTO)
        );

        assertEquals("邮箱或密码错误", exception.getMessage());
        verifyNoInteractions(jwtService);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void shouldRejectBlankEmailWithoutReadingAccount(String email) {
        passwordLoginDTO.setEmail(email);

        BusinessException exception = assertThrows(
                BusinessException.class, () -> webLoginService.loginByEmailPassword(passwordLoginDTO)
        );

        assertEquals("登录邮箱不能为空", exception.getMessage());
        verifyNoInteractions(userAccountMapper, jwtService);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void shouldRejectBlankPasswordWithoutReadingAccount(String password) {
        passwordLoginDTO.setPassword(password);

        BusinessException exception = assertThrows(
                BusinessException.class, () -> webLoginService.loginByEmailPassword(passwordLoginDTO)
        );

        assertEquals("登录密码不能为空", exception.getMessage());
        verifyNoInteractions(userAccountMapper, jwtService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "EDITOR", "ADMIN"})
    void shouldSendWebLoginCodeForEachSupportedRole(String role) {
        userAccount.setRole(role);
        emailCodeLoginDTO.setVerificationCode(null);

        webLoginService.sendLoginEmailCode(emailCodeLoginDTO);

        verify(emailVerificationService).sendCode(2L, 7L, "WEB_LOGIN", "Reader@Example.com");
        verify(jwtService, never()).createWebToken(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "disabled", "GUEST"})
    void shouldSilentlySkipIneligibleAccountWhenSendingCode(String state) {
        applyState(state);

        webLoginService.sendLoginEmailCode(emailCodeLoginDTO);

        verifyNoInteractions(emailVerificationService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "EDITOR", "ADMIN"})
    void shouldConsumeWebLoginCodeAndReturnRealRole(String role) {
        userAccount.setRole(role);

        LoginVO loginVO = webLoginService.loginByEmailCode(emailCodeLoginDTO);

        verify(emailVerificationService).verifyAndConsume(2L, 7L, "WEB_LOGIN", "Reader@Example.com", "123456");
        verify(jwtService).createWebToken(userAccount);
        assertEquals("web-token", loginVO.getToken());
        assertEquals(role, loginVO.getRole());
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "disabled", "GUEST"})
    void shouldRejectCodeLoginForIneligibleAccountWithoutConsumingCode(String state) {
        applyState(state);

        BusinessException exception = assertThrows(
                BusinessException.class, () -> webLoginService.loginByEmailCode(emailCodeLoginDTO)
        );

        assertEquals("验证码错误或已过期，请重新获取", exception.getMessage());
        verify(emailVerificationService).rejectWebCode("WEB_LOGIN", "Reader@Example.com");
        verifyNoInteractions(jwtService);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void shouldRejectBlankCodeWithoutReadingAccount(String code) {
        emailCodeLoginDTO.setVerificationCode(code);

        BusinessException exception = assertThrows(
                BusinessException.class, () -> webLoginService.loginByEmailCode(emailCodeLoginDTO)
        );

        assertEquals("登录验证码不能为空", exception.getMessage());
        verify(emailVerificationService).rejectWebCode("WEB_LOGIN", "Reader@Example.com");
        verifyNoInteractions(userAccountMapper, jwtService);
    }

    @Test
    void shouldNotCreateAccountWhenLoggingInOrSendingCode() {
        webLoginService.loginByEmailPassword(passwordLoginDTO);
        webLoginService.sendLoginEmailCode(emailCodeLoginDTO);
        webLoginService.loginByEmailCode(emailCodeLoginDTO);

        verify(userAccountMapper, never()).insert(any(UserAccount.class));
        verify(userAccountMapper, never()).update(any(UserAccount.class), any());
        verify(userAccountMapper, never()).delete(any());
    }

    @Test
    void shouldNotLoginCodeBeforeConsumingItWhenAccountChangesBetweenSteps() {
        // 发送验证码后账号被禁用，登录前重新核对状态，不再进入验证码校验。
        webLoginService.sendLoginEmailCode(emailCodeLoginDTO);
        userAccount.setEnabled(false);

        BusinessException exception = assertThrows(
                BusinessException.class, () -> webLoginService.loginByEmailCode(emailCodeLoginDTO)
        );

        assertEquals("验证码错误或已过期，请重新获取", exception.getMessage());
        verify(emailVerificationService, never()).verifyAndConsume(any(), any(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldSendAndLoginAdminCreatedEditorWithoutVerifiedEmail() {
        // 管理端创建账号时可能录入邮箱但不写 email_verified_at，公开站不额外要求预验证。
        userAccount.setRole("EDITOR");
        userAccount.setEmailVerifiedAt(null);
        emailCodeLoginDTO.setVerificationCode(null);

        webLoginService.sendLoginEmailCode(emailCodeLoginDTO);

        verify(emailVerificationService).sendCode(2L, 7L, "WEB_LOGIN", "Reader@Example.com");

        emailCodeLoginDTO.setVerificationCode("123456");
        LoginVO loginVO = webLoginService.loginByEmailCode(emailCodeLoginDTO);

        verify(emailVerificationService).verifyAndConsume(2L, 7L, "WEB_LOGIN", "Reader@Example.com", "123456");
        assertEquals("EDITOR", loginVO.getRole());
        assertEquals(7200L, loginVO.getExpiresIn());
    }

    private void applyState(String state) {
        switch (state) {
            case "unknown" -> when(userAccountMapper.selectOne(any())).thenReturn(null);
            case "disabled" -> userAccount.setEnabled(false);
            default -> userAccount.setRole(state);
        }
    }
}
