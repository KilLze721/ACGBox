package org.killze.acgbox.service;

/**
 * 邮箱验证码服务接口，验证码绑定账号、令牌版本、用途和邮箱。
 */
public interface EmailVerificationService {

    /**
     * 限流后生成验证码并发送邮件。
     *
     * @param id 账号 ID，登录验证码从数据库查询，其他用途从当前登录身份获取
     * @param tokenVersion 账号当前令牌版本号
     * @param purpose 验证用途
     * @param email 接收验证码的邮箱
     */
    void sendCode(Long id, Long tokenVersion, String purpose, String email);

    /**
     * 校验并一次性消费验证码，错误次数达到上限后使其失效。
     *
     * @param id 账号 ID，登录验证码从数据库查询，其他用途从当前登录身份获取
     * @param tokenVersion 账号当前令牌版本号
     * @param purpose 验证用途
     * @param email 接收验证码的邮箱
     * @param code 邮箱验证码
     */
    void verifyAndConsume(Long id, Long tokenVersion, String purpose, String email, String code);

    /**
     * 按邮箱和服务端来源限流后发送公开站注册验证码。
     *
     * 注册时账号尚不存在，验证码按注册用途和邮箱单独保存，不绑定账号 ID，
     * 不能与登录、绑定或换绑用途的验证码互相代替。
     *
     * @param email 接收验证码的邮箱
     * @param source 服务端解析的请求来源，用于匿名发码限流
     */
    void sendRegisterCode(String email, String source);

    /**
     * 校验并一次性消费公开站注册验证码，错误次数达到上限后使其失效。
     *
     * @param email 注册邮箱
     * @param code 邮箱验证码
     */
    void verifyAndConsumeRegisterCode(String email, String code);

    /** 注册或登录无法验码时，仅计入对应精确邮箱与用途的累计失败。 */
    void rejectWebCode(String purpose, String email);

    /**
     * 原邮箱验证成功后生成有效期五分钟的换绑凭证，新的凭证覆盖旧凭证。
     *
     * @param id 当前登录账号 ID
     * @param tokenVersion 当前登录令牌版本号
     * @param email 当前绑定的原邮箱
     * @return 邮箱换绑凭证
     */
    String createEmailChangeToken(Long id, Long tokenVersion, String email);

    /**
     * 校验绑定账号、版本和原邮箱的换绑凭证，完成换绑时一次性消费。
     *
     * @param id 当前登录账号 ID
     * @param tokenVersion 当前登录令牌版本号
     * @param email 当前绑定的原邮箱
     * @param emailChangeToken 邮箱换绑凭证
     * @param consume 是否消费凭证
     */
    void verifyEmailChangeToken(Long id, Long tokenVersion, String email, String emailChangeToken, boolean consume);
}
