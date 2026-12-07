package org.killze.acgbox.controller;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.killze.acgbox.service.impl.PasswordLoginTiming;
import org.killze.acgbox.service.impl.WebCaptchaService;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 为公开站密码登录的每个请求创建计时上下文，并统一输出一条汇总日志。
 *
 * 只匹配 POST /web/login/email-password，不入参任何请求内容；
 * 校验失败、业务异常和正常返回都经由同一 finally 输出，避免重复记录。
 */
@Component
@Slf4j
public class PasswordLoginTimingFilter extends OncePerRequestFilter {

    /** 控制器通过该请求属性取用同一次请求的计时上下文。 */
    public static final String REQUEST_ATTRIBUTE = PasswordLoginTimingFilter.class.getName() + ".timing";

    private final WebCaptchaService captchaService;

    public PasswordLoginTimingFilter(WebCaptchaService captchaService) {
        this.captchaService = captchaService;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !("POST".equalsIgnoreCase(request.getMethod())
                && "/web/login/email-password".equals(request.getServletPath()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        PasswordLoginTiming timing = new PasswordLoginTiming();
        timing.captcha(captchaService.enabled());
        request.setAttribute(REQUEST_ATTRIBUTE, timing);
        try {
            filterChain.doFilter(request, response);
        } catch (RuntimeException exception) {
            timing.fail(PasswordLoginTiming.Stage.UNKNOWN, exception);
            throw exception;
        } finally {
            timing.complete();
            timing.log(log);
        }
    }
}
