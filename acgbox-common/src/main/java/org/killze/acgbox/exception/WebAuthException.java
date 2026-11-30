package org.killze.acgbox.exception;

import lombok.Getter;

/** 公开站认证的机器可读错误，供前端区分挑战、重试和限流。 */
@Getter
public final class WebAuthException extends BusinessException {
    private final int code;
    private final Long retryAfterSeconds;

    private WebAuthException(int code, String message, Long retryAfterSeconds) {
        super(message);
        this.code = code;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public static WebAuthException passwordMismatch() {
        return new WebAuthException(500, "邮箱或密码错误", null);
    }

    /** 验码失败仍返回表单错误，同时允许登录流程记录重试状态。 */
    public static WebAuthException emailCodeMismatch(String message) {
        return new WebAuthException(500, message, null);
    }

    public static WebAuthException challengeRequired(String message) {
        return new WebAuthException(4601, message, null);
    }

    public static WebAuthException invalidCaptcha() {
        return new WebAuthException(4602, "人机验证无效、已过期或已使用，请重新验证", null);
    }

    public static WebAuthException captchaUnavailable() {
        return new WebAuthException(4603, "人机验证服务暂不可用，请稍后重试", null);
    }

    public static WebAuthException throttled(long seconds) {
        return new WebAuthException(429, "操作过于频繁，请稍后再试", seconds);
    }
}
