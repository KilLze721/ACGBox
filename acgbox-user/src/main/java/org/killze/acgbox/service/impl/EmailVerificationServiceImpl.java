package org.killze.acgbox.service.impl;

import lombok.extern.slf4j.Slf4j;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.exception.WebAuthException;
import org.killze.acgbox.service.EmailVerificationService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * 邮箱验证码服务实现类，Redis 只保存带密钥的验证码摘要，不保存明文验证码。
 */
@Service
@Slf4j
public class EmailVerificationServiceImpl implements EmailVerificationService {

    private static final RedisScript<Long> RESERVE_SCRIPT = loadScript("redis/account-email/reserve.lua");
    private static final RedisScript<Long> VERIFY_SCRIPT = loadScript("redis/account-email/verify.lua");
    private static final RedisScript<Long> VERIFY_WEB_OTP = loadScript("redis/web-auth/verify-otp.lua");
    private static final RedisScript<Long> REMOVE_SCRIPT = loadScript("redis/account-email/remove.lua");
    private static final RedisScript<Long> LIMIT_SCRIPT = loadScript("redis/account-email/limit.lua");
    private static final RedisScript<Long> SAVE_CHANGE_TOKEN_SCRIPT = loadScript("redis/account-email/save-change-token.lua");
    private static final RedisScript<Long> VERIFY_CHANGE_TOKEN_SCRIPT = loadScript("redis/account-email/verify-change-token.lua");

    /**
     * 公开站注册验证码的 Redis 键前缀，不包含账号 ID，与账号用途的命名空间分离。
     *
     * v2 表示注册邮箱从大小写共享改为按原始值区分；升级后旧版小写键不再命中，
     * 其中的验证码和限流计数自然过期，不会被当作新版本某个精确邮箱的验证码。
     */
    private static final String REGISTER_KEY_PREFIX = "acgbox:account-email:register:v2:";

    /**
     * 单个请求来源在 10 分钟内最多触发 10 次注册发码，避免匿名批量请求。
     */
    private static final int REGISTER_SOURCE_LIMIT = 10;

    private static final long REGISTER_SOURCE_WINDOW_MILLIS = 10 * 60 * 1000L;

    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private ObjectProvider<JavaMailSender> mailSenderProvider;

    @Autowired
    private SecretKey secretKey;

    @Value("${account-email.enabled:false}")
    private boolean enabled;

    @Value("${account-email.from:}")
    private String from;

    /** 公开站邮箱累计失败限制，与单码错误次数和发码冷却独立。 */
    @Value("${web-auth.otp.email-limit:10}")
    private int webEmailLimit = 10;

    @Value("${web-auth.otp.email-window-seconds:600}")
    private long webEmailWindow = 600;

    /**
     * 先原子检查发送额度并保存摘要，再发送验证码邮件。
     */
    @Override
    public void sendCode(Long id, Long tokenVersion, String purpose, String email) {
        checkEnabled();
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null || !StringUtils.hasText(from)) {
            throw new BusinessException("邮件服务尚未配置");
        }
        String operation = switch (purpose) {
            case "BIND" -> "绑定或验证此邮箱";
            case "CHANGE" -> "确认更换账号邮箱";
            case "UNBIND" -> "解除此邮箱与账号的绑定";
            case "LOGIN" -> "使用邮箱验证码登录管理端";
            case "WEB_LOGIN" -> "使用邮箱验证码登录公开站";
            default -> throw new IllegalArgumentException("验证码用途无效");
        };
        String key = buildKey(id, tokenVersion, purpose, email);
        String code = String.format(Locale.ROOT, "%06d", secureRandom.nextInt(1_000_000));
        String digest = createDigest(key, code);
        String prefix = "acgbox:account-email:{" + id + "}:";
        Long result;
        try {
            result = stringRedisTemplate.execute(RESERVE_SCRIPT,
                    List.of(prefix + "cooldown:" + purpose, prefix + "hourly", key), digest);
        } catch (DataAccessException exception) {
            throw new BusinessException("验证码服务暂不可用，请稍后重试");
        }
        if (Long.valueOf(0L).equals(result)) {
            throw new BusinessException("验证码发送过于频繁，请 60 秒后重试");
        }
        if (Long.valueOf(-1L).equals(result)) {
            throw new BusinessException("验证码发送次数已达上限，请稍后重试");
        }
        if (!Long.valueOf(1L).equals(result)) {
            throw new BusinessException("验证码服务暂不可用，请稍后重试");
        }

        deliverCodeMail(mailSender, operation, email, code, key, digest, "账号 ID：" + id);
    }

    /**
     * 公开站注册验证码：先按请求来源限流，再按邮箱执行 60 秒冷却和每小时额度，
     * Redis 键使用注册命名空间和邮箱摘要，不包含任何账号 ID。
     */
    @Override
    public void sendRegisterCode(String email, String source) {
        checkEnabled();
        if (!StringUtils.hasText(email)) {
            throw new BusinessException("注册邮箱不能为空");
        }
        JavaMailSender mailSender = mailSenderProvider.getIfAvailable();
        if (mailSender == null || !StringUtils.hasText(from)) {
            throw new BusinessException("邮件服务尚未配置");
        }
        String sourceDigest = sha256Hex(StringUtils.hasText(source) ? source.trim() : "unknown");
        Long sourceCount;
        try {
            sourceCount = stringRedisTemplate.execute(LIMIT_SCRIPT,
                    List.of(REGISTER_KEY_PREFIX + "source:" + sourceDigest),
                    String.valueOf(REGISTER_SOURCE_WINDOW_MILLIS));
        } catch (DataAccessException exception) {
            throw new BusinessException("验证码服务暂不可用，请稍后重试");
        }
        if (sourceCount == null) {
            throw new BusinessException("验证码服务暂不可用，请稍后重试");
        }
        if (sourceCount > REGISTER_SOURCE_LIMIT) {
            throw new BusinessException("请求过于频繁，请稍后再试");
        }

        // 注册验证码按去空格后的精确邮箱归属，大小写不同互不共用冷却、额度和验证码。
        String emailDigest = registerEmailDigest(email);
        String prefix = REGISTER_KEY_PREFIX + emailDigest + ":";
        String key = prefix + "code";
        String code = String.format(Locale.ROOT, "%06d", secureRandom.nextInt(1_000_000));
        String digest = createDigest(key, code);
        Long result;
        try {
            result = stringRedisTemplate.execute(RESERVE_SCRIPT,
                    List.of(prefix + "cooldown", prefix + "hourly", key), digest);
        } catch (DataAccessException exception) {
            throw new BusinessException("验证码服务暂不可用，请稍后重试");
        }
        if (Long.valueOf(0L).equals(result)) {
            throw new BusinessException("验证码发送过于频繁，请 60 秒后重试");
        }
        if (Long.valueOf(-1L).equals(result)) {
            throw new BusinessException("验证码发送次数已达上限，请稍后重试");
        }
        if (!Long.valueOf(1L).equals(result)) {
            throw new BusinessException("验证码服务暂不可用，请稍后重试");
        }

        deliverCodeMail(mailSender, "注册 ACGBox 公开站账号", email, code, key, digest, "注册流程");
    }

    /**
     * 注册验证码与登录、绑定等用途使用不同 Redis 键，任何用途的验证码都不能互相代替。
     */
    @Override
    public void verifyAndConsumeRegisterCode(String email, String code) {
        checkEnabled();
        if (!StringUtils.hasText(email)) {
            throw new BusinessException("注册邮箱不能为空");
        }
        verifyWebOtp("WEB_REGISTER", email, registerCodeKey(email), code);
    }

    /**
     * 原子校验并消费验证码，每条验证码最多允许五次错误尝试。
     */
    @Override
    public void verifyAndConsume(Long id, Long tokenVersion, String purpose, String email, String code) {
        checkEnabled();
        if ("WEB_LOGIN".equals(purpose)) {
            verifyWebOtp(purpose, email, buildKey(id, tokenVersion, purpose, email), code);
            return;
        }
        if (code == null || !code.matches("[0-9]{6}")) {
            throw new BusinessException("验证码必须为 6 位数字");
        }
        String key = buildKey(id, tokenVersion, purpose, email);
        Long result;
        try {
            result = stringRedisTemplate.execute(VERIFY_SCRIPT, List.of(key), createDigest(key, code));
        } catch (DataAccessException exception) {
            throw new BusinessException("验证码服务暂不可用，请稍后重试");
        }
        if (!Long.valueOf(1L).equals(result)) {
            throw new BusinessException("验证码错误或已过期，请重新获取");
        }
    }

    /** 没有可验的账号也占用失败次数，但不会读取或消费已有验证码。 */
    @Override
    public void rejectWebCode(String purpose, String email) {
        executeWebOtp(purpose, email, null, "");
    }

    /** 即使验证码不存在或格式错误，仍按精确邮箱和用途累计失败。 */
    private void verifyWebOtp(String purpose, String email, String key, String code) {
        boolean valid = code != null && code.matches("[0-9]{6}");
        String digest = valid ? createDigest(key, code) : "";
        long result = executeWebOtp(purpose, email, valid ? key : null, digest);
        if (result == 0) {
            String message = valid ? "验证码错误或已过期，请重新获取"
                    : StringUtils.hasText(code) ? "验证码必须为 6 位数字" : "验证码不能为空";
            throw WebAuthException.emailCodeMismatch(message);
        }
    }

    /** 与现有验证码键在同一 Redis 实例执行，成功消费时原子清除累计失败。 */
    private long executeWebOtp(String purpose, String email, String codeKey, String digest) {
        String failureKey = "acgbox:web-auth:otp:email:" + purpose + ":" + sha256Hex(email.trim());
        var keys = codeKey == null ? List.of(failureKey) : List.of(failureKey, codeKey);
        Long result;
        try {
            if (webEmailLimit < 1 || webEmailWindow < 1) {
                throw new BusinessException("验证码服务暂不可用，请稍后重试");
            }
            result = stringRedisTemplate.execute(VERIFY_WEB_OTP, keys, digest,
                    Integer.toString(webEmailLimit), Long.toString(webEmailWindow));
        } catch (DataAccessException exception) {
            throw new BusinessException("验证码服务暂不可用，请稍后重试");
        }
        if (result == null || result < 0) throw new BusinessException("验证码服务暂不可用，请稍后重试");
        if (result > 1) throw WebAuthException.throttled(result - 1);
        return result;
    }

    /**
     * 换绑凭证使用安全随机数，Redis 仅保存摘要，且原子设置五分钟有效期。
     */
    @Override
    public String createEmailChangeToken(Long id, Long tokenVersion, String email) {
        checkEnabled();
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        String emailChangeToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String key = buildKey(id, tokenVersion, "CHANGE_TOKEN", email);
        try {
            Long result = stringRedisTemplate.execute(SAVE_CHANGE_TOKEN_SCRIPT,
                    List.of(key), createDigest(key, emailChangeToken));
            if (!Long.valueOf(1L).equals(result)) {
                throw new BusinessException("验证码服务暂不可用，请稍后重试");
            }
        } catch (DataAccessException exception) {
            throw new BusinessException("验证码服务暂不可用，请稍后重试");
        }
        return emailChangeToken;
    }

    /**
     * 发送新邮箱验证码时只校验凭证，最终换绑时原子校验并删除凭证。
     */
    @Override
    public void verifyEmailChangeToken(Long id, Long tokenVersion, String email,
                                       String emailChangeToken, boolean consume) {
        checkEnabled();
        if (emailChangeToken == null || !emailChangeToken.matches("[A-Za-z0-9_-]{43}")) {
            throw new BusinessException("请先验证原邮箱后再换绑");
        }
        String key = buildKey(id, tokenVersion, "CHANGE_TOKEN", email);
        Long result;
        try {
            result = stringRedisTemplate.execute(VERIFY_CHANGE_TOKEN_SCRIPT,
                    List.of(key), createDigest(key, emailChangeToken), consume ? "1" : "0");
        } catch (DataAccessException exception) {
            throw new BusinessException("验证码服务暂不可用，请稍后重试");
        }
        if (!Long.valueOf(1L).equals(result)) {
            throw new BusinessException("邮箱换绑凭证无效或已过期，请重新验证原邮箱");
        }
    }

    private void checkEnabled() {
        if (!enabled) {
            throw new BusinessException("邮箱验证码功能尚未启用");
        }
    }

    /**
     * 组装并发送验证码邮件；发送失败时只删除本次摘要并保留限流计数。
     */
    private void deliverCodeMail(JavaMailSender mailSender, String operation, String email, String code,
                                 String codeKey, String digest, String logContext) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("ACGBox 账号邮箱验证码");
        message.setText("您正在" + operation + "，验证码为：" + code
                + "。验证码 5 分钟内有效，只能使用一次，请勿向他人提供。若非本人操作，请忽略此邮件并检查账号安全。");
        try {
            mailSender.send(message);
        } catch (MailException exception) {
            // 发送失败时仅删除本次摘要，保留限流计数，避免故障期间被重复触发发信。
            try {
                stringRedisTemplate.execute(REMOVE_SCRIPT, List.of(codeKey), digest);
            } catch (DataAccessException cleanupException) {
                log.warn("邮件发送失败后的验证码清理未完成，{}", logContext);
            }
            log.warn("邮箱验证码发送失败，{}，异常类型：{}", logContext, exception.getClass().getSimpleName());
            throw new BusinessException("验证码邮件发送失败，请稍后重试");
        }
    }

    /**
     * 注册验证码只按邮箱归属，使用注册命名空间，避免复用账号 ID 或账号用途的键。
     */
    private String registerCodeKey(String email) {
        return REGISTER_KEY_PREFIX + registerEmailDigest(email) + ":code";
    }

    /**
     * 注册验证码键使用去空格后的原始邮箱，保留大小写差异，与公开站邮箱登录的匹配规则一致。
     */
    private String registerEmailDigest(String email) {
        return sha256Hex(email.trim());
    }

    /**
     * 生成不暴露原文的 SHA-256 十六进制摘要，用于 Redis 键。
     */
    private String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("无法生成摘要", exception);
        }
    }

    /**
     * 同一账号的键使用相同哈希槽，邮箱摘要保留大小写差异且不在键中暴露邮箱。
     */
    private String buildKey(Long id, Long tokenVersion, String purpose, String email) {
        return "acgbox:account-email:{" + id + "}:code:" + tokenVersion + ":" + purpose + ":" + sha256Hex(email);
    }

    /**
     * 摘要包含用途键，避免不同账号、版本、邮箱或用途之间互用验证码。
     */
    private String createDigest(String key, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(secretKey);
            return HexFormat.of().formatHex(mac.doFinal(
                    ("account-email\n" + key + "\n" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("无法生成验证码摘要", exception);
        }
    }

    private static RedisScript<Long> loadScript(String path) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setLocation(new ClassPathResource(path));
        script.setResultType(Long.class);
        return script;
    }
}
