package org.killze.acgbox.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.killze.acgbox.dto.web.WebLoginEmailCodeDTO;
import org.killze.acgbox.dto.web.WebLoginEmailPasswordDTO;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.exception.WebAuthException;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.killze.acgbox.service.EmailVerificationService;
import org.killze.acgbox.service.JwtService;
import org.killze.acgbox.service.WebLoginService;
import org.killze.acgbox.vo.user.LoginVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Set;

/**
 * 公开站登录服务实现类。
 *
 * 复用账号表、密码编码器、邮箱验证码和 JWT 基础设施，允许已有启用的 USER、EDITOR、ADMIN
 * 通过公开入口登录；签发的是 audience 为 jwt.web-audience 的公开站令牌，
 * 管理端接口不接受该令牌，管理端账号仍需使用 /admin/login 下的入口取得管理凭证。
 */
@Service
public class WebLoginServiceImpl implements WebLoginService {

    /**
     * 公开站登录验证码用途，与其他用途使用不同的 Redis 键，验证码不能互相代替。
     */
    private static final String EMAIL_CODE_PURPOSE = "WEB_LOGIN";

    /**
     * 公开站允许登录的账号角色；返回的 role 为账号真实角色，但令牌不能用于管理接口。
     */
    private static final Set<String> ALLOWED_ROLES = Set.of("USER", "EDITOR", "ADMIN");

    @Autowired
    private UserAccountMapper userAccountMapper;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private EmailVerificationService emailVerificationService;

    @Value("${jwt.expiration}")
    private Long expiration;

    /**
     * 校验邮箱、密码、启用状态和角色，认证失败统一返回相同提示。
     *
     * @param loginDTO 登录信息
     * @return 登录信息
     */
    @Override
    public LoginVO loginByEmailPassword(WebLoginEmailPasswordDTO loginDTO) {
        if (!StringUtils.hasText(loginDTO.getEmail())) {
            throw new BusinessException("登录邮箱不能为空");
        }
        if (!StringUtils.hasText(loginDTO.getPassword())) {
            throw new BusinessException("登录密码不能为空");
        }

        // 沿用账号的邮箱约定：去除首尾空格后区分大小写匹配。
        UserAccount userAccount = userAccountMapper.selectOne(new LambdaQueryWrapper<UserAccount>()
                .eq(UserAccount::getEmail, loginDTO.getEmail().trim()));
        // 账号不存在、密码错误、角色不受支持和已禁用使用同一条提示，不暴露账号状态。
        if (userAccount == null
                || !passwordEncoder.matches(loginDTO.getPassword(), userAccount.getPasswordHash())
                || !Boolean.TRUE.equals(userAccount.getEnabled())
                || !ALLOWED_ROLES.contains(userAccount.getRole())) {
            throw WebAuthException.passwordMismatch();
        }
        return createLoginVO(userAccount);
    }

    /**
     * 仅向已录入邮箱且已启用的 USER、EDITOR、ADMIN 发送验证码。
     * 不符合条件时不发送邮件并正常返回，避免通过响应直接枚举账号。
     *
     * @param loginDTO 邮箱验证码发送信息
     */
    @Override
    public void sendLoginEmailCode(WebLoginEmailCodeDTO loginDTO) {
        UserAccount userAccount = findEmailCodeAccount(loginDTO.getEmail());
        if (userAccount == null) {
            return;
        }
        // 收件地址取自账号当前录入的邮箱，不采用请求中可能不同的原值。
        emailVerificationService.sendCode(userAccount.getId(), userAccount.getTokenVersion(),
                EMAIL_CODE_PURPOSE, userAccount.getEmail());
    }

    /**
     * 按数据库中的当前账号版本校验并消费验证码，登录前再次核对角色和状态。
     *
     * @param loginDTO 邮箱验证码登录信息
     * @return 登录信息
     */
    @Override
    public LoginVO loginByEmailCode(WebLoginEmailCodeDTO loginDTO) {
        if (!StringUtils.hasText(loginDTO.getVerificationCode())) {
            emailVerificationService.rejectWebCode(EMAIL_CODE_PURPOSE, loginDTO.getEmail());
            throw WebAuthException.emailCodeMismatch("登录验证码不能为空");
        }
        if (!loginDTO.getVerificationCode().matches("[0-9]{6}")) {
            emailVerificationService.rejectWebCode(EMAIL_CODE_PURPOSE, loginDTO.getEmail());
            throw WebAuthException.emailCodeMismatch("验证码必须为 6 位数字");
        }
        UserAccount userAccount = findEmailCodeAccount(loginDTO.getEmail());
        if (userAccount == null) {
            emailVerificationService.rejectWebCode(EMAIL_CODE_PURPOSE, loginDTO.getEmail());
            throw WebAuthException.emailCodeMismatch("验证码错误或已过期，请重新获取");
        }
        emailVerificationService.verifyAndConsume(userAccount.getId(), userAccount.getTokenVersion(),
                EMAIL_CODE_PURPOSE, userAccount.getEmail(), loginDTO.getVerificationCode());
        return createLoginVO(userAccount);
    }

    /**
     * 沿用区分大小写的邮箱查询，只读取验证码登录需要的字段，不读取密码哈希。
     *
     * 公开站只要求账号已录入该邮箱：管理端创建账号时可能录入邮箱但不写验证时间，
     * 公开站也不额外要求邮箱预验证。一次性验证码通过即表示本次登录持有该邮箱，
     * 不因此创建账号、修改资料或标记邮箱已验证。
     *
     * @param email 登录邮箱
     * @return 符合公开站验证码登录条件的账号，不符合时返回空
     */
    private UserAccount findEmailCodeAccount(String email) {
        if (!StringUtils.hasText(email)) {
            throw new BusinessException("登录邮箱不能为空");
        }
        UserAccount userAccount = userAccountMapper.selectOne(new LambdaQueryWrapper<UserAccount>()
                .select(UserAccount::getId, UserAccount::getUsername, UserAccount::getEmail,
                        UserAccount::getRole, UserAccount::getEnabled, UserAccount::getTokenVersion)
                .eq(UserAccount::getEmail, email.trim()));
        if (userAccount == null || !Boolean.TRUE.equals(userAccount.getEnabled())
                || !ALLOWED_ROLES.contains(userAccount.getRole())) {
            return null;
        }
        return userAccount;
    }

    /**
     * 为校验通过的账号签发公开站令牌并组装登录信息，role 返回账号真实角色。
     *
     * @param userAccount 校验通过的账号
     * @return 登录信息
     */
    private LoginVO createLoginVO(UserAccount userAccount) {
        return LoginVO.builder()
                .token(jwtService.createWebToken(userAccount))
                .expiresIn(expiration)
                .id(userAccount.getId())
                .username(userAccount.getUsername())
                .role(userAccount.getRole())
                .build();
    }
}
