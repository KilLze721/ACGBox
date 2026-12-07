package org.killze.acgbox.service.impl;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 密码登录分段耗时记录的格式与阶段测试，不连接 Redis 或数据库。
 */
class PasswordLoginTimingTests {

    private ListAppender<ILoggingEvent> appender;
    private Logger logger;

    @BeforeEach
    void setUp() {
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
    void shouldMarkUnexecutedSegmentsAsNotRun() {
        PasswordLoginTiming timing = new PasswordLoginTiming();
        timing.succeed();

        String line = log(timing);

        assertTrue(line.contains("totalMs="));
        assertTrue(line.contains("lockMs=未执行"));
        assertTrue(line.contains("flagMs=未执行"));
        assertTrue(line.contains("credentialMs=未执行"));
        assertTrue(line.contains("captcha=DISABLED"));
        assertTrue(line.contains("result=SUCCESS"));
        assertTrue(line.contains("stage=NONE"));
        assertTrue(line.contains("lock=NOT_RUN"));
        assertTrue(line.contains("release=NOT_RUN"));
        assertTrue(line.contains("exception=NONE"));
    }

    @Test
    void shouldMeasureExecutedSegmentsInMilliseconds() throws Exception {
        PasswordLoginTiming timing = new PasswordLoginTiming();
        timing.captcha(true);
        timing.beginLock();
        Thread.sleep(12);
        timing.endLock();
        timing.beginFlag();
        Thread.sleep(6);
        timing.endFlag();
        timing.beginCredential();
        Thread.sleep(8);
        timing.endCredential();
        timing.succeed();

        String line = log(timing);

        assertTrue(number(line, "lockMs") >= 5, line);
        assertTrue(number(line, "flagMs") >= 2, line);
        assertTrue(number(line, "credentialMs") >= 2, line);
        assertTrue(line.contains("captcha=ENABLED"));
        assertTrue(line.contains("result=SUCCESS"));
    }

    @Test
    void shouldKeepFirstFailureStageAndOnlyExceptionType() {
        PasswordLoginTiming timing = new PasswordLoginTiming();
        timing.fail(PasswordLoginTiming.Stage.TICKET_VERIFY,
                new IllegalStateException("票据原文不应出现在日志中"));
        timing.fail(PasswordLoginTiming.Stage.FLAG_CLEAR,
                new DataAccessResourceFailureException("Redis 地址不应出现在日志中"));

        String line = log(timing);

        assertTrue(line.contains("result=FAILURE"));
        assertTrue(line.contains("stage=TICKET_VERIFY"));
        assertTrue(line.contains("exception=IllegalStateException"));
        assertFalse(line.contains("票据原文"));
        assertFalse(line.contains("Redis 地址"));
    }

    @Test
    void shouldDistinguishLockBusyAndRedisError() {
        PasswordLoginTiming busy = new PasswordLoginTiming();
        busy.lockBusy();
        busy.fail(PasswordLoginTiming.Stage.LOCK_ACQUIRE);
        assertTrue(log(busy).contains("lock=BUSY"));

        PasswordLoginTiming error = new PasswordLoginTiming();
        error.lockRedisError();
        error.fail(PasswordLoginTiming.Stage.LOCK_ACQUIRE);
        assertTrue(log(error).contains("lock=REDIS_ERROR"));
    }

    @Test
    void shouldRecordReleaseFailureWithoutChangingResult() {
        PasswordLoginTiming timing = new PasswordLoginTiming();
        timing.releaseFailed();
        timing.succeed();

        String line = log(timing);

        assertTrue(line.contains("release=FAILED"));
        assertTrue(line.contains("result=SUCCESS"));
    }

    @Test
    void shouldNotLogForDisabledTiming() {
        PasswordLoginTiming timing = PasswordLoginTiming.disabled();
        timing.succeed();
        timing.log(logger);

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
