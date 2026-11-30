package org.killze.acgbox.service.impl;

import org.killze.acgbox.config.WebCaptchaProperties;
import org.killze.acgbox.exception.WebAuthException;
import org.killze.acgbox.vo.web.WebCaptchaConfigVO;
import org.killze.acgbox.vo.web.WebCaptchaConfigVO.SceneIds;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/** 公开站服务端验票以及按精确邮箱记录密码挑战状态。 */
@Service
public class WebCaptchaService {
    private static final String PREFIX = "acgbox:web-auth:captcha:";
    private static final Duration TICKET_TTL = Duration.ofMinutes(5);
    private static final Duration CHALLENGE_TTL = Duration.ofMinutes(10);
    private static final Duration PASSWORD_LEASE = Duration.ofSeconds(30);
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>();

    static {
        RELEASE.setLocation(new ClassPathResource("redis/web-auth/release-password.lua"));
        RELEASE.setResultType(Long.class);
    }

    private final WebCaptchaProperties properties;
    private final TencentCaptchaClient client;
    private final StringRedisTemplate redis;

    public WebCaptchaService(WebCaptchaProperties properties, TencentCaptchaClient client, StringRedisTemplate redis) {
        this.properties = properties;
        this.client = client;
        this.redis = redis;
    }

    /** 场景由端点固定选择，不能由客户端指定。 */
    public enum Action { REGISTER_CODE, LOGIN_CODE, PASSWORD_RETRY }

    /** 未启用时只返回开关；启用但配置不完整时不伪装成关闭。 */
    public WebCaptchaConfigVO config() {
        if (!properties.isEnabled()) return new WebCaptchaConfigVO(false, null);
        requireConfigured();
        return new WebCaptchaConfigVO(true, new SceneIds(properties.getRegisterCode().getAppId().toString(),
                properties.getLoginCode().getAppId().toString(), properties.getPasswordRetry().getAppId().toString()));
    }

    /** 人机票据通过指定场景的云端校验后，还须在 Redis 原子标记为已使用。 */
    public void verify(Action action, String ticket, String randstr, String source) {
        if (!properties.isEnabled()) return;
        requireConfigured();
        if (!StringUtils.hasText(ticket) || !StringUtils.hasText(randstr)) {
            throw WebAuthException.challengeRequired("请先完成人机验证");
        }
        if (ticket.length() > 4096 || randstr.length() > 128 || ticket.startsWith("trerror")) {
            throw WebAuthException.invalidCaptcha();
        }
        var scene = switch (action) {
            case REGISTER_CODE -> properties.getRegisterCode();
            case LOGIN_CODE -> properties.getLoginCode();
            case PASSWORD_RETRY -> properties.getPasswordRetry();
        };
        String key = PREFIX + "ticket:" + digest(ticket);
        if (exists(key) || !client.verify(properties, scene, ticket, randstr, source) || !reserve(key, "1", TICKET_TTL)) {
            throw WebAuthException.invalidCaptcha();
        }
    }

    /** 同一邮箱的密码尝试串行执行，防止并发请求同时通过首次免验检查。 */
    public <T> T passwordAttempt(String email, String ticket, String randstr, String source, Supplier<T> authenticate) {
        if (!properties.isEnabled()) return authenticate.get();
        requireConfigured();
        String prefix = PREFIX + "password:" + digest(email.trim());
        String owner = UUID.randomUUID().toString();
        if (!reserve(prefix + ":lease", owner, PASSWORD_LEASE)) throw WebAuthException.captchaUnavailable();
        try {
            if (exists(prefix)) verify(Action.PASSWORD_RETRY, ticket, randstr, source);
            T result;
            try {
                result = authenticate.get();
            } catch (WebAuthException exception) {
                if (exception.getCode() != 500) throw exception;
                redis.opsForValue().set(prefix, "1", CHALLENGE_TTL);
                throw WebAuthException.challengeRequired(exception.getMessage());
            }
            redis.delete(prefix);
            return result;
        } catch (DataAccessException exception) {
            throw WebAuthException.captchaUnavailable();
        } finally {
            try {
                redis.execute(RELEASE, List.of(prefix + ":lease"), owner);
            } catch (DataAccessException ignored) {
                // 释放失败时让短租约自然过期，不覆盖已确定的认证结果。
            }
        }
    }

    /** 三个应用必须配置完整且互不相同，防止票据跨动作使用。 */
    private void requireConfigured() {
        var scenes = List.of(properties.getRegisterCode(), properties.getLoginCode(), properties.getPasswordRetry());
        if (!StringUtils.hasText(properties.getSecretId()) || !StringUtils.hasText(properties.getSecretKey())
                || scenes.stream().anyMatch(scene -> scene.getAppId() == null || scene.getAppId() < 1
                        || !StringUtils.hasText(scene.getAppSecret()))
                || scenes.stream().map(WebCaptchaProperties.Scene::getAppId).distinct().count() != scenes.size()) {
            throw WebAuthException.captchaUnavailable();
        }
    }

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
        try {
            Boolean result = redis.opsForValue().setIfAbsent(key, value, ttl);
            if (result == null) throw WebAuthException.captchaUnavailable();
            return result;
        } catch (DataAccessException exception) {
            throw WebAuthException.captchaUnavailable();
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
