package org.killze.acgbox.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.mapper.UserAccountMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Locale;

/**
 * 注册账号写入器，在独立事务内完成邮箱锁定、唯一性复核和账号插入。
 *
 * 单独成类是为了让调用方能在编号冲突时重新开启事务重试：
 * PostgreSQL 事务内发生唯一约束错误后不能继续执行后续语句。
 */
@Component
public class RegisterAccountWriter {

    @Autowired
    private UserAccountMapper userAccountMapper;

    /**
     * 写入新注册的普通账号，角色、启用状态和邮箱验证时间全部由服务端决定。
     *
     * @param email 已去空格的注册邮箱
     * @param passwordHash BCrypt 密码哈希
     * @return 写入成功的账号
     */
    @Transactional(rollbackFor = Exception.class)
    public UserAccount createAccount(String email, String passwordHash) {
        // 按小写邮箱加事务级咨询锁，串行化同一邮箱（含大小写变体）的并发注册。
        userAccountMapper.lockEmailForRegistration(email);
        if (userAccountMapper.exists(new LambdaQueryWrapper<UserAccount>()
                .apply("lower(email) = lower({0})", email))) {
            throw new BusinessException("该邮箱已注册，请直接登录");
        }

        Long id = userAccountMapper.selectNextAccountId();
        LocalDateTime now = LocalDateTime.now();
        UserAccount userAccount = UserAccount.builder()
                .id(id)
                .username(formatUsername(id))
                .email(email)
                .passwordHash(passwordHash)
                .role("USER")
                .enabled(true)
                .emailVerifiedAt(now)
                .tokenVersion(0L)
                .createdAt(now)
                .updatedAt(now)
                .build();
        userAccountMapper.insertRegisteredAccount(userAccount);
        return userAccount;
    }

    /**
     * 用户名取数据库分配的自增 ID，至少补足四位数字，不截断更大的编号。
     *
     * @param id 账号 ID
     * @return box_ 前缀的登录用户名
     */
    static String formatUsername(Long id) {
        return String.format(Locale.ROOT, "box_%04d", id);
    }
}
