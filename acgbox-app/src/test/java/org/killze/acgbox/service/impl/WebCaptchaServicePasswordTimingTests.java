package org.killze.acgbox.service.impl;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.killze.acgbox.config.WebCaptchaProperties;
import org.killze.acgbox.exception.WebAuthException;
import org.killze.acgbox.service.WebCaptchaService;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 密码登录在成功、密码错误、锁占用和 Redis 故障时的分段耗时与阶段测试。
 *
 * 使用模拟 Redis 和日志收集器，不连接真实服务。
 */
class WebCaptchaServicePasswordTimingTests {

    private WebCaptchaProperties properties;
    private StringRedisTemplate redis;
    private ValueOperations<String, String> values;
    private WebCaptchaService service;
    private ListAppender<ILoggingEvent> appender;
    private Logger logger;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        properties = new WebCaptchaProperties();
        redis = mock(StringRedisTemplate.class);
        values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(redis.hasKey(anyString())).thenReturn(false);
        when(redis.delete(anyString())).thenReturn(true);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(true);
        service = new WebCaptchaServiceImpl(properties, mock(TianaiSliderCaptcha.class), redis);

        logger = (Logger) LoggerFactory.getLogger(PasswordLoginTiming.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
    }

    @Test
    void shouldLogCredentialTimingWhenCaptchaIsDisabled() {
        properties.setEnabled(false);
        PasswordLoginTiming timing = new PasswordLoginTiming();

        String result = service.passwordAttempt("reader@example.com", null, () -> "ok", timing);
        timing.succeed();
        String line = log(timing);

        assertEquals("ok", result);
        assertTrue(line.contains("captcha=DISABLED"), line);
        assertTrue(line.contains("lockMs=未执行"), line);
        assertTrue(line.contains("flagMs=未执行"), line);
        assertTrue(number(line, "credentialMs") >= 0, line);
        assertTrue(line.contains("result=SUCCESS"), line);
        assertTrue(line.contains("stage=NONE"), line);
        assertTrue(line.contains("lock=NOT_RUN"), line);
        assertFalse(line.contains("reader@example.com"), line);
        verifyNoInteractions(redis);
    }

    @Test
    void shouldLogCredentialFailureAndKeepOriginalError() {
        properties.setEnabled(true);
        PasswordLoginTiming timing = new PasswordLoginTiming();

        WebAuthException error = assertThrows(WebAuthException.class,
                () -> service.passwordAttempt("reader@example.com", "ticket", () -> {
                    throw WebAuthException.passwordMismatch();
                }, timing));
        timing.fail(PasswordLoginTiming.Stage.UNKNOWN, error);
        String line = log(timing);

        assertEquals(500, error.getCode());
        assertEquals("邮箱或密码错误", error.getMessage());
        assertTrue(line.contains("stage=CREDENTIAL_VERIFY"), line);
        assertTrue(line.contains("result=FAILURE"), line);
        assertTrue(line.contains("exception=WebAuthException"), line);
        assertTrue(line.contains("lock=ACQUIRED"), line);
        assertTrue(number(line, "lockMs") >= 0, line);
        assertTrue(number(line, "flagMs") >= 0, line);
        assertTrue(number(line, "credentialMs") >= 0, line);
        assertFalse(line.contains("flagMs=未执行"), line);
        verify(values).set(anyString(), eq("1"), any(Duration.class));
    }

    @Test
    void shouldLogLockBusyAsLockStage() {
        properties.setEnabled(true);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenReturn(false);
        PasswordLoginTiming timing = new PasswordLoginTiming();

        WebAuthException error = assertThrows(WebAuthException.class,
                () -> service.passwordAttempt("reader@example.com", "ticket", () -> "ok", timing));
        timing.fail(PasswordLoginTiming.Stage.UNKNOWN, error);
        String line = log(timing);

        assertEquals(4603, error.getCode());
        assertTrue(line.contains("stage=LOCK_ACQUIRE"), line);
        assertTrue(line.contains("lock=BUSY"), line);
        assertTrue(number(line, "lockMs") >= 0, line);
        assertTrue(line.contains("flagMs=未执行"), line);
        assertTrue(line.contains("credentialMs=未执行"), line);
        assertFalse(line.contains("exception=WebAuthException") && line.contains("CREDENTIAL_VERIFY"), line);
    }

    @Test
    void shouldLogLockRedisErrorDistinctFromBusy() {
        properties.setEnabled(true);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class)))
                .thenThrow(new DataAccessResourceFailureException("offline"));
        PasswordLoginTiming timing = new PasswordLoginTiming();

        WebAuthException error = assertThrows(WebAuthException.class,
                () -> service.passwordAttempt("reader@example.com", "ticket", () -> "ok", timing));
        timing.fail(PasswordLoginTiming.Stage.UNKNOWN, error);
        String line = log(timing);

        assertTrue(line.contains("stage=LOCK_ACQUIRE"), line);
        assertTrue(line.contains("lock=REDIS_ERROR"), line);
        assertTrue(number(line, "lockMs") >= 0, line);
        assertTrue(line.contains("credentialMs=未执行"), line);
    }

    @Test
    void shouldLogFlagReadFailureAsFlagStage() {
        properties.setEnabled(true);
        when(redis.hasKey(anyString())).thenThrow(new DataAccessResourceFailureException("offline"));
        PasswordLoginTiming timing = new PasswordLoginTiming();

        WebAuthException error = assertThrows(WebAuthException.class,
                () -> service.passwordAttempt("reader@example.com", "ticket", () -> "ok", timing));
        timing.fail(PasswordLoginTiming.Stage.UNKNOWN, error);
        String line = log(timing);

        assertTrue(line.contains("stage=FLAG_READ"), line);
        assertTrue(line.contains("lock=ACQUIRED"), line);
        assertTrue(number(line, "flagMs") >= 0, line);
        assertTrue(line.contains("credentialMs=未执行"), line);
    }

    @Test
    void shouldLogTicketFailureAsTicketStage() {
        properties.setEnabled(true);
        when(redis.hasKey(anyString())).thenReturn(true);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenReturn(0L);
        PasswordLoginTiming timing = new PasswordLoginTiming();

        WebAuthException error = assertThrows(WebAuthException.class,
                () -> service.passwordAttempt("reader@example.com", "ticket", () -> "ok", timing));
        timing.fail(PasswordLoginTiming.Stage.UNKNOWN, error);
        String line = log(timing);

        assertEquals(4602, error.getCode());
        assertTrue(line.contains("stage=TICKET_VERIFY"), line);
        assertTrue(line.contains("lock=ACQUIRED"), line);
        assertTrue(number(line, "flagMs") >= 0, line);
        assertTrue(line.contains("credentialMs=未执行"), line);
    }

    @Test
    void shouldLogClearFailureAsClearStage() {
        properties.setEnabled(true);
        when(redis.delete(anyString())).thenThrow(new DataAccessResourceFailureException("offline"));
        PasswordLoginTiming timing = new PasswordLoginTiming();

        WebAuthException error = assertThrows(WebAuthException.class,
                () -> service.passwordAttempt("reader@example.com", "ticket", () -> "ok", timing));
        timing.fail(PasswordLoginTiming.Stage.UNKNOWN, error);
        String line = log(timing);

        assertEquals(4603, error.getCode());
        assertTrue(line.contains("stage=FLAG_CLEAR"), line);
        assertTrue(line.contains("result=FAILURE"), line);
        assertTrue(number(line, "credentialMs") >= 0, line);
    }

    @Test
    void shouldKeepLoginWhenOnlyReleaseFails() {
        properties.setEnabled(true);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenThrow(new DataAccessResourceFailureException("offline"));
        PasswordLoginTiming timing = new PasswordLoginTiming();

        String result = service.passwordAttempt("reader@example.com", null, () -> "ok", timing);
        timing.succeed();
        String line = log(timing);

        assertEquals("ok", result);
        assertTrue(line.contains("result=SUCCESS"), line);
        assertTrue(line.contains("release=FAILED"), line);
    }

    @Test
    void shouldNotLogForSharedEmailCodeAndRegisterAttempts() {
        properties.setEnabled(false);

        service.emailCodeAttempt("reader@example.com", null, () -> "code");
        service.registerAttempt("reader@example.com", null, () -> "register");

        assertTrue(appender.list.isEmpty());
    }

    private String log(PasswordLoginTiming timing) {
        timing.log(logger);
        return appender.list.getLast().getFormattedMessage();
    }

    private long number(String line, String field) {
        Matcher matcher = Pattern.compile(field + "=(\\d+)").matcher(line);
        assertTrue(matcher.find(), line);
        return Long.parseLong(matcher.group(1));
    }
}
