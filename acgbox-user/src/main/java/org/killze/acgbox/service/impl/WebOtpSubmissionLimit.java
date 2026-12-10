package org.killze.acgbox.service.impl;

import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.exception.WebAuthException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.List;

/** 两类公开站 OTP 提交按服务端连接来源共享一个固定窗口。 */
@Service
public class WebOtpSubmissionLimit {
    private static final DefaultRedisScript<Long> SUBMIT = new DefaultRedisScript<>();

    static {
        SUBMIT.setLocation(new ClassPathResource("redis/web-auth/limit-submission.lua"));
        SUBMIT.setResultType(Long.class);
    }

    private final StringRedisTemplate redis;
    private final int limit;
    private final long windowSeconds;

    public WebOtpSubmissionLimit(StringRedisTemplate redis,
            @Value("${web-auth.otp.source-limit:20}") int limit,
            @Value("${web-auth.otp.source-window-seconds:60}") long windowSeconds) {
        if (limit < 1 || windowSeconds < 1) throw new IllegalArgumentException("验证码提交限流窗口和次数必须为正数");
        this.redis = redis;
        this.limit = limit;
        this.windowSeconds = windowSeconds;
    }

    /** 被拦截的请求不续期，Redis 不可用时不继续验码。 */
    public void check(String source) {
        String key = "acgbox:web-auth:otp:source:" + WebCaptchaServiceImpl.digest(source);
        applyLimit(key, limit, windowSeconds, false);
    }

    /** 取图和滑块校验共享来源额度，但不占用邮件 OTP 的提交额度。 */
    public void checkCaptcha(String source) {
        String key = "acgbox:web-auth:captcha:source:" + WebCaptchaServiceImpl.digest(source);
        applyLimit(key, 20, 60L, true);
    }

    private void applyLimit(String key, int limit, long windowSeconds, boolean captcha) {
        Long result;
        try {
            result = redis.execute(SUBMIT, List.of(key), Integer.toString(limit), Long.toString(windowSeconds));
        } catch (DataAccessException exception) {
            throw unavailable(captcha);
        }
        if (result == null || result < 0) throw unavailable(captcha);
        if (result > 0) throw WebAuthException.throttled(result);
    }

    private BusinessException unavailable(boolean captcha) {
        return captcha ? WebAuthException.captchaUnavailable() : new BusinessException("验证码服务暂不可用，请稍后重试");
    }
}
