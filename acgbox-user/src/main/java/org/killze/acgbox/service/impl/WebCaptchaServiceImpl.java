package org.killze.acgbox.service.impl;

import org.killze.acgbox.config.WebCaptchaProperties;
import org.killze.acgbox.service.WebCaptchaService;
import org.killze.acgbox.service.WebCaptchaService.Action;
import org.killze.acgbox.exception.WebAuthException;
import org.killze.acgbox.vo.web.WebCaptchaConfigVO;
import org.killze.acgbox.dto.web.WebCaptchaVerifyDTO;
import org.killze.acgbox.vo.web.WebCaptchaChallengeVO;
import org.killze.acgbox.vo.web.WebCaptchaTicketVO;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/** 公开站服务端验票以及按精确邮箱记录密码挑战状态。 */
@Service
public class WebCaptchaServiceImpl implements WebCaptchaService {
    private static final String PREFIX = "acgbox:web-auth:captcha:";
    private static final Duration TICKET_TTL = Duration.ofSeconds(120);
    private static final Duration IMAGE_TTL = Duration.ofSeconds(120);
    private static final Duration CHALLENGE_TTL = Duration.ofMinutes(10);
    private static final Duration PASSWORD_LEASE = Duration.ofSeconds(30);
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>();
    private static final DefaultRedisScript<Long> CONSUME_TICKET = new DefaultRedisScript<>();
    private static final DefaultRedisScript<String> TAKE_CHALLENGE = new DefaultRedisScript<>();

    static {
        RELEASE.setLocation(new ClassPathResource("redis/web-auth/release-password.lua"));
        RELEASE.setResultType(Long.class);
        CONSUME_TICKET.setLocation(new ClassPathResource("redis/web-auth/consume-ticket.lua"));
        CONSUME_TICKET.setResultType(Long.class);
        TAKE_CHALLENGE.setLocation(new ClassPathResource("redis/web-auth/take-challenge.lua"));
        TAKE_CHALLENGE.setResultType(String.class);
    }

    private final WebCaptchaProperties properties;
    private final TianaiSliderCaptcha slider;
    private final StringRedisTemplate redis;
    private final SecureRandom random = new SecureRandom();
    private final JsonMapper json = JsonMapper.builder().build();

    public WebCaptchaServiceImpl(WebCaptchaProperties properties, TianaiSliderCaptcha slider, StringRedisTemplate redis) {
        this.properties = properties;
        this.slider = slider;
        this.redis = redis;
    }

    /** 配置入口只公布开关，不发放挑战。 */
    @Override
    public WebCaptchaConfigVO config() {
        return new WebCaptchaConfigVO(properties.isEnabled());
    }

    /** 密码登录耗时日志使用，标明当前是否执行人机验证相关步骤。 */
    @Override
    public boolean enabled() {
        return properties.isEnabled();
    }

    /** 生成滑块，并把用途和校验数据一起写入 Redis。 */
    @Override
    public WebCaptchaChallengeVO challenge(String scene) {
        requireEnabled();
        Action action = switch (scene == null ? "" : scene) {
            case "registerCode" -> Action.REGISTER_CODE;
            case "loginCode" -> Action.LOGIN_CODE;
            case "passwordRetry" -> Action.PASSWORD_RETRY;
            case "loginCodeRetry" -> Action.LOGIN_CODE_RETRY;
            case "registerCodeRetry" -> Action.REGISTER_CODE_RETRY;
            default -> throw WebAuthException.invalidCaptcha();
        };
        String id = newToken();
        var generated = slider.generate(id);
        String value = json.writeValueAsString(new ChallengeState(action, generated.answer()));
        if (!reserve(PREFIX + "image:" + digest(id), value, IMAGE_TTL)) throw WebAuthException.captchaUnavailable();
        return generated.view();
    }

    /** 每张挑战仅可校验一次；并发提交只有一个请求取到服务端答案。 */
    @Override
    public WebCaptchaTicketVO exchange(WebCaptchaVerifyDTO request) {
        requireEnabled();
        if (request == null || !isToken(request.id()) || request.data() == null) throw WebAuthException.invalidCaptcha();
        try {
            String value = redis.execute(TAKE_CHALLENGE, List.of(PREFIX + "image:" + digest(request.id())));
            if (value == null) throw WebAuthException.invalidCaptcha();
            var state = json.readValue(value, ChallengeState.class);
            if (!slider.matches(request.data(), state.answer())) throw WebAuthException.invalidCaptcha();
            String ticket = newToken();
            if (!reserve(PREFIX + "local-ticket:" + digest(ticket), state.action().name(), TICKET_TTL)) {
                throw WebAuthException.captchaUnavailable();
            }
            return new WebCaptchaTicketVO(ticket);
        } catch (DataAccessException | tools.jackson.core.JacksonException exception) {
            throw WebAuthException.captchaUnavailable();
        }
    }

    /** 仅匹配用途的业务票据会被原子消费，旧验证码服务的票据不可用。 */
    @Override
    public void verify(Action action, String ticket) {
        if (!properties.isEnabled()) return;
        if (!StringUtils.hasText(ticket)) {
            throw WebAuthException.challengeRequired("请先完成人机验证");
        }
        if (!isToken(ticket)) throw WebAuthException.invalidCaptcha();
        try {
            Long used = redis.execute(CONSUME_TICKET, List.of(PREFIX + "local-ticket:" + digest(ticket)), action.name());
            if (used == null) throw WebAuthException.captchaUnavailable();
            if (used != 1L) throw WebAuthException.invalidCaptcha();
        } catch (DataAccessException exception) {
            throw WebAuthException.captchaUnavailable();
        }
    }

    /** 密码校验失败后，仅后续提交要求滑块。 */
    @Override
    public <T> T passwordAttempt(String email, String ticket, Supplier<T> authenticate) {
        return passwordAttempt(email, ticket, authenticate, PasswordLoginTiming.disabled());
    }

    /** 密码登录专用入口，额外记录锁、失败标记和账号密码校验的分段耗时。 */
    @Override
    public <T> T passwordAttempt(String email, String ticket, Supplier<T> authenticate,
                                 PasswordLoginTiming timing) {
        return protectedAttempt(email, ticket, "password:", Action.PASSWORD_RETRY, authenticate, timing);
    }

    /** 邮箱验证码登录的重试状态与发码、密码登录分开。 */
    @Override
    public <T> T emailCodeAttempt(String email, String ticket, Supplier<T> authenticate) {
        return protectedAttempt(email, ticket, "email-code:", Action.LOGIN_CODE_RETRY, authenticate,
                PasswordLoginTiming.disabled());
    }

    /** 注册验码失败后的滑块票据不与注册发码或验证码登录互用。 */
    @Override
    public <T> T registerAttempt(String email, String ticket, Supplier<T> register) {
        return protectedAttempt(email, ticket, "register-code:", Action.REGISTER_CODE_RETRY, register,
                PasswordLoginTiming.disabled());
    }

    /** 同一用途按邮箱串行处理，失败先反馈表单错误，再保护下一次提交。 */
    private <T> T protectedAttempt(String email, String ticket, String scope, Action action,
                                   Supplier<T> authenticate, PasswordLoginTiming timing) {
        if (!properties.isEnabled()) {
            timing.captcha(false);
            timing.beginCredential();
            try {
                return authenticate.get();
            } catch (RuntimeException exception) {
                timing.fail(PasswordLoginTiming.Stage.CREDENTIAL_VERIFY, exception);
                throw exception;
            } finally {
                timing.endCredential();
            }
        }

        timing.captcha(true);
        String prefix = PREFIX + scope + digest(email.trim());
        String owner = UUID.randomUUID().toString();
        boolean locked;
        try {
            locked = reserve(prefix + ":lease", owner, PASSWORD_LEASE, timing);
        } catch (RuntimeException exception) {
            timing.fail(PasswordLoginTiming.Stage.LOCK_ACQUIRE, exception);
            throw exception;
        }
        if (!locked) {
            timing.fail(PasswordLoginTiming.Stage.LOCK_ACQUIRE);
            throw WebAuthException.captchaUnavailable();
        }
        try {
            boolean flagged;
            timing.beginFlag();
            try {
                flagged = exists(prefix);
            } catch (RuntimeException exception) {
                timing.fail(PasswordLoginTiming.Stage.FLAG_READ, exception);
                throw exception;
            } finally {
                timing.endFlag();
            }
            if (flagged) {
                try {
                    verify(action, ticket);
                } catch (RuntimeException exception) {
                    timing.fail(PasswordLoginTiming.Stage.TICKET_VERIFY, exception);
                    throw exception;
                }
            }
            T result;
            WebAuthException mismatch = null;
            timing.beginCredential();
            try {
                try {
                    result = authenticate.get();
                } catch (WebAuthException exception) {
                    if (exception.getCode() != 500) {
                        timing.fail(PasswordLoginTiming.Stage.CREDENTIAL_VERIFY, exception);
                        throw exception;
                    }
                    mismatch = exception;
                    result = null;
                } catch (RuntimeException exception) {
                    timing.fail(PasswordLoginTiming.Stage.CREDENTIAL_VERIFY, exception);
                    throw exception;
                }
            } finally {
                timing.endCredential();
            }
            if (mismatch != null) {
                // 认证已失败；写失败标记不属于账号密码校验耗时。
                try {
                    redis.opsForValue().set(prefix, "1", CHALLENGE_TTL);
                } catch (RuntimeException exception) {
                    timing.fail(PasswordLoginTiming.Stage.FLAG_WRITE, exception);
                    throw exception;
                }
                timing.fail(PasswordLoginTiming.Stage.CREDENTIAL_VERIFY, mismatch);
                throw mismatch;
            }
            try {
                redis.delete(prefix);
            } catch (RuntimeException exception) {
                timing.fail(PasswordLoginTiming.Stage.FLAG_CLEAR, exception);
                throw exception;
            }
            return result;
        } catch (DataAccessException exception) {
            throw WebAuthException.captchaUnavailable();
        } finally {
            try {
                redis.execute(RELEASE, List.of(prefix + ":lease"), owner);
                timing.releaseOk();
            } catch (DataAccessException ignored) {
                // 释放失败时让短租约自然过期，不覆盖已确定的认证结果。
                timing.releaseFailed();
            }
        }
    }

    /** 关闭时不生成或兑换滑块挑战。 */
    private void requireEnabled() {
        if (!properties.isEnabled()) throw WebAuthException.captchaUnavailable();
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private boolean isToken(String value) {
        return value != null && value.matches("[A-Za-z0-9_-]{43}");
    }

    /** Redis 中保存的用途和天爱校验数据仅对服务端可见。 */
    private record ChallengeState(Action action, Map<String, Object> answer) { }

    private boolean exists(String key) {
        try {
            Boolean result = redis.hasKey(key);
            if (result == null) throw WebAuthException.captchaUnavailable();
            return result;
        } catch (DataAccessException exception) {
            throw WebAuthException.captchaUnavailable();
        }
    }

    private boolean reserve(String key, String value, Duration ttl) {
        return reserve(key, value, ttl, PasswordLoginTiming.disabled());
    }

    private boolean reserve(String key, String value, Duration ttl, PasswordLoginTiming timing) {
        timing.beginLock();
        try {
            Boolean result = redis.opsForValue().setIfAbsent(key, value, ttl);
            if (result == null) {
                timing.lockUnavailable();
                throw WebAuthException.captchaUnavailable();
            }
            if (result) {
                timing.lockAcquired();
            } else {
                timing.lockBusy();
            }
            return result;
        } catch (DataAccessException exception) {
            timing.lockRedisError();
            throw WebAuthException.captchaUnavailable();
        } finally {
            timing.endLock();
        }
    }

    /** Redis 键仅保存邮箱、来源或票据的摘要，不记录原文。 */
    static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("无法生成摘要", exception);
        }
    }
}
