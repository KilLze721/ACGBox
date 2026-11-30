package org.killze.acgbox.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.killze.acgbox.service.impl.WebOtpSubmissionLimit;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.function.Consumer;

/** 公开站滑块及邮件 OTP 在解析请求体前按来源限流，使用不同额度。 */
@Configuration
public class WebOtpSubmissionConfig implements WebMvcConfigurer {
    private final WebOtpSubmissionLimit submissionLimit;
    private final WebCaptchaProperties captchaProperties;

    public WebOtpSubmissionConfig(WebOtpSubmissionLimit submissionLimit, WebCaptchaProperties captchaProperties) {
        this.submissionLimit = submissionLimit;
        this.captchaProperties = captchaProperties;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        addSourceLimit(registry, "POST", submissionLimit::check, "/web/register", "/web/login/email-code");
        Consumer<String> captchaLimit = source -> {
            if (captchaProperties.isEnabled()) submissionLimit.checkCaptcha(source);
        };
        addSourceLimit(registry, "GET", captchaLimit, "/web/auth/captcha/challenge");
        addSourceLimit(registry, "POST", captchaLimit, "/web/auth/captcha/verify");
    }

    /** 仅匹配声明的方法和路径，不读取外部转发头。 */
    private void addSourceLimit(InterceptorRegistry registry, String method, Consumer<String> limit, String... paths) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                if (method.equals(request.getMethod())) limit.accept(request.getRemoteAddr());
                return true;
            }
        }).addPathPatterns(paths);
    }
}
