package org.killze.acgbox.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.killze.acgbox.entity.user.UserProfile;

/** 本人资料读写；头像保留规则在 PostgreSQL 的冲突更新中执行。 */
public interface UserProfileMapper extends BaseMapper<UserProfile> {

    /** 首次写入创建一行；并发更新时 KEEP 使用数据库中当前头像。 */
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select(value = """
            INSERT INTO user_profile AS current_profile (user_id, nickname, bio, avatar_url)
            VALUES (#{userId}, #{nickname}, #{bio}, #{avatarUrl})
            ON CONFLICT (user_id) DO UPDATE SET
                nickname = EXCLUDED.nickname,
                bio = EXCLUDED.bio,
                avatar_url = CASE WHEN #{keepAvatar} THEN current_profile.avatar_url ELSE EXCLUDED.avatar_url END,
                updated_at = statement_timestamp()
            RETURNING user_id, nickname, bio, avatar_url, created_at, updated_at
            """, affectData = true)
    UserProfile saveProfile(@Param("userId") Long userId, @Param("nickname") String nickname,
                            @Param("bio") String bio, @Param("avatarUrl") String avatarUrl,
                            @Param("keepAvatar") boolean keepAvatar);
}
