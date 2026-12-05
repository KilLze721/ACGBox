package org.killze.acgbox.entity.user;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 本人显示资料，以现有账号 ID 为主键；未编辑的账号不必建行。 */
@Data
@TableName("user_profile")
public class UserProfile {
    @TableId(type = IdType.INPUT)
    private Long userId;
    private String nickname;
    private String bio;
    private String avatarUrl;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
