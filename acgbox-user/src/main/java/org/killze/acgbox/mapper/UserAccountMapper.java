package org.killze.acgbox.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.killze.acgbox.entity.user.UserAccount;

public interface UserAccountMapper extends BaseMapper<UserAccount> {

    /**
     * 读取 user_account 现有自增序列的下一个值，供注册时预分配账号 ID。
     *
     * @return 下一个账号 ID
     */
    @Select("SELECT nextval(pg_get_serial_sequence('user_account', 'id'))")
    Long selectNextAccountId();

    /**
     * 在注册事务内按邮箱（忽略大小写）加咨询锁，串行化同一邮箱的并发注册。
     *
     * @param email 注册邮箱
     * @return 固定返回 1，仅用于执行锁定
     */
    @Select("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtextextended(lower(#{email}), 0))) AS email_lock")
    Integer lockEmailForRegistration(@Param("email") String email);

    /**
     * 按显式 ID 写入注册账号，用户名由调用方根据同一 ID 生成。
     *
     * @param userAccount 待写入账号
     * @return 影响行数
     */
    @Insert("INSERT INTO user_account (id, username, email, password_hash, role, enabled, email_verified_at, "
            + "token_version, created_at, updated_at) VALUES (#{id}, #{username}, #{email}, #{passwordHash}, "
            + "#{role}, #{enabled}, #{emailVerifiedAt}, #{tokenVersion}, #{createdAt}, #{updatedAt})")
    int insertRegisteredAccount(UserAccount userAccount);
}
