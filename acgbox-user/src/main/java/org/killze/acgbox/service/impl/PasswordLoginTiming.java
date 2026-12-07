package org.killze.acgbox.service.impl;

import org.slf4j.Logger;

import java.util.concurrent.TimeUnit;

/**
 * 公开站邮箱密码登录的分段耗时记录。
 *
 * 只有密码登录创建启用实例；验证码登录和注册复用共享的禁用实例，不产生额外日志。
 * 计时使用 System.nanoTime() 单调时钟，统一输出毫秒；未执行的分段输出“未执行”。
 */
public final class PasswordLoginTiming {

    /** 失败阶段固定值，便于日志检索；成功时为 NONE。 */
    public enum Stage {
        NONE, LOCK_ACQUIRE, FLAG_READ, TICKET_VERIFY, CREDENTIAL_VERIFY, FLAG_WRITE, FLAG_CLEAR, UNKNOWN
    }

    /** 登录锁结果，区分被占用与 Redis 异常。 */
    public enum LockState { NOT_RUN, ACQUIRED, BUSY, REDIS_ERROR, UNAVAILABLE }

    /** 锁释放结果，释放失败不影响已确定的登录结果。 */
    public enum ReleaseState { NOT_RUN, OK, FAILED }

    private static final String NOT_RUN = "未执行";
    private static final PasswordLoginTiming DISABLED = new PasswordLoginTiming(false);

    private final boolean active;
    private final long startNanos;

    private boolean success;
    private Stage stage = Stage.NONE;
    private String exceptionType = "NONE";
    private boolean captchaEnabled;
    private LockState lockState = LockState.NOT_RUN;
    private ReleaseState releaseState = ReleaseState.NOT_RUN;

    private long lockStart;
    private long flagStart;
    private long credentialStart;
    private Long lockNanos;
    private Long flagNanos;
    private Long credentialNanos;

    public PasswordLoginTiming() {
        this(true);
    }

    private PasswordLoginTiming(boolean active) {
        this.active = active;
        this.startNanos = active ? System.nanoTime() : 0L;
    }

    /** 共享的验证码登录和注册路径使用该实例，所有记录方法均为空操作。 */
    public static PasswordLoginTiming disabled() {
        return DISABLED;
    }

    public void captcha(boolean enabled) {
        if (active) {
            captchaEnabled = enabled;
        }
    }

    void beginLock() {
        if (active) {
            lockStart = System.nanoTime();
        }
    }

    void endLock() {
        if (active && lockNanos == null) {
            lockNanos = System.nanoTime() - lockStart;
        }
    }

    void lockAcquired() {
        if (active) {
            lockState = LockState.ACQUIRED;
        }
    }

    void lockBusy() {
        if (active) {
            lockState = LockState.BUSY;
        }
    }

    void lockRedisError() {
        if (active) {
            lockState = LockState.REDIS_ERROR;
        }
    }

    void lockUnavailable() {
        if (active) {
            lockState = LockState.UNAVAILABLE;
        }
    }

    void beginFlag() {
        if (active) {
            flagStart = System.nanoTime();
        }
    }

    void endFlag() {
        if (active && flagNanos == null) {
            flagNanos = System.nanoTime() - flagStart;
        }
    }

    void beginCredential() {
        if (active) {
            credentialStart = System.nanoTime();
        }
    }

    void endCredential() {
        if (active && credentialNanos == null) {
            credentialNanos = System.nanoTime() - credentialStart;
        }
    }

    /** 记录失败阶段和异常类型；先到的阶段优先，不把后续收尾错误算成密码校验失败。 */
    public void fail(Stage candidate, Throwable error) {
        if (!active) {
            return;
        }
        success = false;
        if (stage == Stage.NONE) {
            stage = candidate;
        }
        if (error != null && "NONE".equals(exceptionType)) {
            exceptionType = error.getClass().getSimpleName();
        }
    }

    /** 只有阶段、没有异常对象的失败，例如登录锁已被占用。 */
    public void fail(Stage candidate) {
        fail(candidate, null);
    }

    public void succeed() {
        if (active) {
            success = true;
            stage = Stage.NONE;
        }
    }

    /** 请求收尾时补记未知阶段，避免既未成功也没有明确失败阶段的日志。 */
    public void complete() {
        if (active && !success && stage == Stage.NONE) {
            stage = Stage.UNKNOWN;
        }
    }

    void releaseOk() {
        if (active) {
            releaseState = ReleaseState.OK;
        }
    }

    void releaseFailed() {
        if (active) {
            releaseState = ReleaseState.FAILED;
        }
    }

    /**
     * 输出一条汇总日志。
     *
     * 不包含邮箱、密码、令牌、票据、验证码、Redis 键或原始异常消息；
     * 未执行的分段显示“未执行”，与真实执行但接近 0 毫秒区分。
     */
    public void log(Logger logger) {
        if (!active) {
            return;
        }
        logger.info("公开站密码登录耗时: totalMs={} lockMs={} flagMs={} credentialMs={} "
                        + "captcha={} result={} stage={} lock={} release={} exception={}",
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos),
                segment(lockNanos), segment(flagNanos), segment(credentialNanos),
                captchaEnabled ? "ENABLED" : "DISABLED",
                success ? "SUCCESS" : "FAILURE",
                stage, lockState, releaseState, exceptionType);
    }

    private static Object segment(Long nanos) {
        return nanos == null ? NOT_RUN : TimeUnit.NANOSECONDS.toMillis(nanos);
    }
}
