package org.killze.acgbox.controller;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.killze.acgbox.service.impl.PasswordLoginTiming;
import org.killze.acgbox.service.impl.WebCaptchaService;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 密码登录计时过滤器的单请求单日志、异常收尾和路径范围测试。
 */
class PasswordLoginTimingFilterTests {

    private PasswordLoginTimingFilter filter;
    private ListAppender<ILoggingEvent> appender;
    private Logger logger;

    @BeforeEach
    void setUp() {
        WebCaptchaService captcha = mock(WebCaptchaService.class);
        when(captcha.enabled()).thenReturn(false);
        filter = new PasswordLoginTimingFilter(captcha);
        logger = (Logger) LoggerFactory.getLogger(PasswordLoginTimingFilter.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
    }

    @Test
    void shouldLogFailureEvenWhenRequestFailsBeforeController() throws Exception {
        MockHttpServletRequest request = loginRequest();
        RuntimeException failure = new IllegalStateException("敏感异常消息不应出现在日志中");
        FilterChain chain = (req, res) -> {
            throw failure;
        };

        assertThrows(IllegalStateException.class,
                () -> filter.doFilter(request, new MockHttpServletResponse(), chain));

        String line = appender.list.getLast().getFormattedMessage();
        assertTrue(line.contains("result=FAILURE"), line);
        assertTrue(line.contains("stage=UNKNOWN"), line);
        assertTrue(line.contains("exception=IllegalStateException"), line);
        assertTrue(line.matches(".*totalMs=\\d+.*"), line);
        assertTrue(line.contains("lockMs=未执行"), line);
        assertFalse(line.contains("敏感异常消息"), line);
    }

    @Test
    void shouldLogOneSuccessLineForCompletedLogin() throws Exception {
        MockHttpServletRequest request = loginRequest();
        FilterChain chain = (req, res) -> {
            PasswordLoginTiming timing = (PasswordLoginTiming) req.getAttribute(
                    PasswordLoginTimingFilter.REQUEST_ATTRIBUTE);
            timing.succeed();
        };

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertTrue(appender.list.size() == 1);
        String line = appender.list.getFirst().getFormattedMessage();
        assertTrue(line.contains("result=SUCCESS"), line);
        assertTrue(line.contains("stage=NONE"), line);
    }

    @Test
    void shouldIgnoreOtherRequests() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/web/users/1/profile");
        request.setServletPath("/web/users/1/profile");
        FilterChain chain = (req, res) -> {
        };

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertTrue(appender.list.isEmpty());
    }

    private MockHttpServletRequest loginRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/web/login/email-password");
        request.setServletPath("/web/login/email-password");
        return request;
    }
}
