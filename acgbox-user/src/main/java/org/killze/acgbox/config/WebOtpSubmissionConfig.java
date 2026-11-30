package org.killze.acgbox.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.killze.acgbox.service.impl.WebOtpSubmissionLimit;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** 仅在两个公开站 OTP 提交入口解析请求体之前检查共同的来源额度。 */
@Configuration
public class WebOtpSubmissionConfig implements WebMvcConfigurer {
    private final WebOtpSubmissionLimit submissionLimit;

    public WebOtpSubmissionConfig(WebOtpSubmissionLimit submissionLimit) {
        this.submissionLimit = submissionLimit;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if ("POST".equals(request.getMethod())) submissionLimit.check(request.getRemoteAddr());
                return true;
            }
        }).addPathPatterns("/web/register", "/web/login/email-code");
    }
}
