package org.killze.acgbox.web.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.killze.acgbox.web.mapper.UserCollectionMapper.CollectionRow;
import org.killze.acgbox.web.mapper.UserCollectionMapper.RatingSummaryRow;

import java.math.BigDecimal;

/**
 * 本人收藏与评分的读写，以及社区评分的只读聚合。
 *
 * 状态写入使用主键冲突更新，评分写入只更新已有收藏，两者都不会隐式新建收藏。
 */
public interface UserCollectionMapper {

    /** 读取当前账号对一部作品的收藏状态和评分，未收藏时无结果。 */
    @Select("""
            SELECT status, rating
            FROM user_collection
            WHERE user_id = #{userId} AND target_type = #{targetType} AND target_id = #{targetId}
            """)
    CollectionRow select(@Param("userId") Long userId, @Param("targetType") String targetType,
                         @Param("targetId") long targetId);

    /** 首次收藏创建记录，重复或并发提交只更新状态并保留已有评分。 */
    @Insert("""
            INSERT INTO user_collection (user_id, target_type, target_id, status)
            VALUES (#{userId}, #{targetType}, #{targetId}, #{status})
            ON CONFLICT (user_id, target_type, target_id) DO UPDATE SET
                status = EXCLUDED.status,
                updated_at = statement_timestamp()
            """)
    int upsertStatus(@Param("userId") Long userId, @Param("targetType") String targetType,
                     @Param("targetId") long targetId, @Param("status") String status);

    /** 取消收藏时连同个人评分一起删除。 */
    @Delete("""
            DELETE FROM user_collection
            WHERE user_id = #{userId} AND target_type = #{targetType} AND target_id = #{targetId}
            """)
    int delete(@Param("userId") Long userId, @Param("targetType") String targetType,
               @Param("targetId") long targetId);

    /** 只更新已有收藏；rating 为 null 表示清除评分，记录保留。 */
    @Update("""
            UPDATE user_collection
            SET rating = #{rating,jdbcType=SMALLINT}, updated_at = statement_timestamp()
            WHERE user_id = #{userId} AND target_type = #{targetType} AND target_id = #{targetId}
            """)
    int updateRating(@Param("userId") Long userId, @Param("targetType") String targetType,
                     @Param("targetId") long targetId, @Param("rating") Integer rating);

    /** 只按 user_collection 中 1 到 10 的有效评分聚合，不读取管理端个人评分。 */
    @Select("""
            SELECT COUNT(*) AS rating_count,
                   ROUND(AVG(rating)::numeric, 1) AS average_rating,
                   COUNT(*) FILTER (WHERE rating = 1) AS score1,
                   COUNT(*) FILTER (WHERE rating = 2) AS score2,
                   COUNT(*) FILTER (WHERE rating = 3) AS score3,
                   COUNT(*) FILTER (WHERE rating = 4) AS score4,
                   COUNT(*) FILTER (WHERE rating = 5) AS score5,
                   COUNT(*) FILTER (WHERE rating = 6) AS score6,
                   COUNT(*) FILTER (WHERE rating = 7) AS score7,
                   COUNT(*) FILTER (WHERE rating = 8) AS score8,
                   COUNT(*) FILTER (WHERE rating = 9) AS score9,
                   COUNT(*) FILTER (WHERE rating = 10) AS score10
            FROM user_collection
            WHERE target_type = #{targetType} AND target_id = #{targetId} AND rating IS NOT NULL
            """)
    RatingSummaryRow selectRatingSummary(@Param("targetType") String targetType,
                                         @Param("targetId") long targetId);

    /** 单条收藏的读取投影。 */
    record CollectionRow(String status, Integer rating) { }

    /** 社区评分聚合投影，各分值计数顺序与接口分布一致。 */
    record RatingSummaryRow(long ratingCount, BigDecimal averageRating,
                            long score1, long score2, long score3, long score4, long score5,
                            long score6, long score7, long score8, long score9, long score10) { }
}
