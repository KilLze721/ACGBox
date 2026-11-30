package org.killze.acgbox.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.extern.slf4j.Slf4j;
import org.killze.acgbox.dto.web.WebRegisterDTO;
import org.killze.acgbox.dto.web.WebRegisterEmailCodeDTO;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.exception.WebAuthException;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.killze.acgbox.service.EmailVerificationService;
import org.killze.acgbox.service.JwtService;
import org.killze.acgbox.service.WebRegisterService;
import org.killze.acgbox.vo.user.LoginVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;

/**
 * 公开站邮箱注册服务实现类。
 *
 * 只创建新的普通账号，不读取也不修改任何已有账号；角色、用户名、启用状态和
 * 邮箱验证时间全部由服务端生成，客户端传入的同名字段不会生效。
 */
@Service
@Slf4j
public class WebRegisterServiceImpl implements WebRegisterService {

    /**
     * 历史手工用户名占用派生编号时的最大尝试次数，每次重试使用新的序列值。
     */
    private static final int MAX_USERNAME_ATTEMPTS = 5;

    /** 邮箱唯一索引名，用于区分邮箱冲突和编号冲突。 */
    private static final String EMAIL_CONSTRAINT = "uk_user_account_email_lower";

    /** 用户名唯一索引名，用于识别历史用户名占用了本次生成的编号。 */
    private static final String USERNAME_CONSTRAINT = "uk_user_account_username_lower";

    @Autowired
    private UserAccountMapper userAccountMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private EmailVerificationService emailVerificationService;

    @Autowired
    private RegisterAccountWriter registerAccountWriter;

    @Value("${jwt.expiration}")
    private Long expiration;

    /**
     * 注册发码不查询账号，未知或已注册邮箱都走同一限流和受理流程，避免暴露账号是否存在。
     */
    @Override
    public void sendEmailCode(WebRegisterEmailCodeDTO registerDTO, String source) {
        emailVerificationService.sendRegisterCode(registerDTO.getEmail().trim(), source);
    }

    /**
     * 校验邮箱、密码和注册验证码后创建账号，写入成功后才签发公开站令牌。
     */
    @Override
    public LoginVO register(WebRegisterDTO registerDTO) {
        String email = registerDTO.getEmail().trim();
        String password = registerDTO.getPassword();
        if (!StringUtils.hasText(password)) {
            throw new BusinessException("密码不能为空");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException("密码不能超过 72 个 UTF-8 字节");
        }
        String code = registerDTO.getVerificationCode();
        if (!StringUtils.hasText(code) || !code.matches("[0-9]{6}")) {
            emailVerificationService.rejectWebCode("WEB_REGISTER", email);
            throw WebAuthException.emailCodeMismatch(StringUtils.hasText(code) ? "验证码必须为 6 位数字" : "验证码不能为空");
        }
        // 已有账号直接提示登录，不消耗验证码，也不重新创建或修改账号。
        if (isEmailRegistered(email)) {
            emailVerificationService.rejectWebCode("WEB_REGISTER", email);
            throw new BusinessException("该邮箱已注册，请直接登录");
        }

        emailVerificationService.verifyAndConsumeRegisterCode(email, code);
        String passwordHash = passwordEncoder.encode(password);
        UserAccount userAccount = createAccount(email, passwordHash);

        return LoginVO.builder()
                .token(jwtService.createWebToken(userAccount))
                .expiresIn(expiration)
                .id(userAccount.getId())
                .username(userAccount.getUsername())
                .role(userAccount.getRole())
                .build();
    }

    /**
     * 注册前按去除首尾空格后的精确邮箱检查，与现有账号流程的等值匹配一致。
     */
    private boolean isEmailRegistered(String email) {
        return userAccountMapper.exists(new LambdaQueryWrapper<UserAccount>()
                .eq(UserAccount::getEmail, email));
    }

    /**
     * 由 PostgreSQL 分配账号 ID；历史用户名占用派生编号时按唯一约束换下一个编号。
     */
    private UserAccount createAccount(String email, String passwordHash) {
        for (int attempt = 1; attempt <= MAX_USERNAME_ATTEMPTS; attempt++) {
            try {
                return registerAccountWriter.createAccount(email, passwordHash);
            } catch (DuplicateKeyException exception) {
                if (mentionsConstraint(exception, EMAIL_CONSTRAINT)) {
                    throw new BusinessException("该邮箱已注册，请直接登录");
                }
                if (!mentionsConstraint(exception, USERNAME_CONSTRAINT)) {
                    throw new BusinessException("注册暂时不可用，请稍后重试");
                }
                log.warn("注册编号对应的用户名已被占用，重试下一个编号，第 {} 次", attempt);
            }
        }
        throw new BusinessException("注册暂时不可用，请稍后重试");
    }

    /**
     * PostgreSQL 的唯一约束错误信息包含索引名，用于区分邮箱冲突和用户名冲突。
     */
    private boolean mentionsConstraint(DuplicateKeyException exception, String constraint) {
        String message = exception.getMostSpecificCause().getMessage();
        return message != null && message.contains(constraint);
    }
}
