package org.killze.acgbox.service.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.killze.acgbox.exception.BusinessException;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 注册验证码按精确邮箱保存和校验的测试。
 *
 * 用有状态的 Redis 脚本替身模拟发码摘要、一次性消费与来源计数，
 * 不连接真实 Redis，也不发送真实邮件。
 */
class RegisterCodeCaseSensitivityTests {

    private EmailVerificationServiceImpl service;
    private StringRedisTemplate redis;
    private JavaMailSender mailSender;
    private Map<String, String> stored;

    @BeforeEach
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        mailSender = mock(JavaMailSender.class);
        service = new EmailVerificationServiceImpl();
        ReflectionTestUtils.setField(service, "stringRedisTemplate", redis);
        ReflectionTestUtils.setField(service, "mailSenderProvider",
                new StaticListableBeanFactory(Map.of("mailSender", mailSender)).getBeanProvider(JavaMailSender.class));
        ReflectionTestUtils.setField(service, "secretKey", new SecretKeySpec(
                "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "from", "noreply@example.com");

        stored = new HashMap<>();
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenAnswer(invocation -> {
                    List<String> keys = invocation.getArgument(1);
                    String argument = invocation.getArgument(2);
                    if (keys.size() == 3) {
                        // 发码：第三个键存验证码摘要
                        stored.put(keys.get(2), argument);
                        return 1L;
                    }
                    if (!argument.matches("[0-9a-f]{64}")) {
                        // 来源限流窗口参数不是摘要
                        return 1L;
                    }
                    // 验码：只有摘要匹配才一次性消费
                    String digest = stored.get(keys.get(0));
                    if (digest == null || !digest.equals(argument)) {
                        return 0L;
                    }
                    stored.remove(keys.get(0));
                    return 1L;
                });
    }

    @Test
    void shouldNotAcceptCodeSentToDifferentEmailCase() {
        service.sendRegisterCode("Case-Test@example.com", "203.0.113.9");
        String code = sentCodes().get(0);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.verifyAndConsumeRegisterCode("case-test@example.com", code));
        assertEquals("验证码错误或已过期，请重新获取", exception.getMessage());

        // 同一验证码在发送时的精确邮箱上仍然有效。
        service.verifyAndConsumeRegisterCode("Case-Test@example.com", code);
    }

    @Test
    void shouldAcceptBothExactEmailsWithTheirOwnCodes() {
        service.sendRegisterCode("Case-Test@example.com", "203.0.113.9");
        service.sendRegisterCode("case-test@example.com", "203.0.113.9");
        List<String> codes = sentCodes();

        assertEquals(2, codes.size());
        assertEquals(2, stored.size());
        service.verifyAndConsumeRegisterCode("Case-Test@example.com", codes.get(0));
        service.verifyAndConsumeRegisterCode("case-test@example.com", codes.get(1));
        assertTrue(stored.isEmpty());
    }

    @Test
    void shouldConsumeRegisterCodeOnlyOnce() {
        service.sendRegisterCode("Case-Test@example.com", "203.0.113.9");
        String code = sentCodes().get(0);

        service.verifyAndConsumeRegisterCode("Case-Test@example.com", code);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.verifyAndConsumeRegisterCode("Case-Test@example.com", code));
        assertEquals("验证码错误或已过期，请重新获取", exception.getMessage());
    }

    private List<String> sentCodes() {
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender, atLeastOnce()).send(captor.capture());
        List<String> codes = new ArrayList<>();
        for (SimpleMailMessage message : captor.getAllValues()) {
            Matcher matcher = Pattern.compile("验证码为：([0-9]{6})").matcher(message.getText());
            assertTrue(matcher.find());
            codes.add(matcher.group(1));
        }
        return codes;
    }
}
