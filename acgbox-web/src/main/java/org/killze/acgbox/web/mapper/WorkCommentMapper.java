package org.killze.acgbox.web.mapper;

import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 作品评论读写。
 *
 * 公开查询只读取 VISIBLE 评论且要求作者账号仍启用；管理端查询可按作品和可见性筛选。
 * 作者删除使用 id 与 authorId 同一条件，保证只有本人能删除。
 */
public interface WorkCommentMapper {

    /** 写入评论并返回数据库分配的 bigint ID。 */
    Long insert(@Param("targetType") String targetType, @Param("targetId") long targetId,
                @Param("authorId") long authorId, @Param("content") String content);

    /** 按 ID 读取公开评论，供写入后返回新评论使用。 */
    PublicRow selectPublicById(@Param("id") long id);

    /** 公开评论分页，按发布时间和 ID 倒序。 */
    List<PublicRow> selectPublicPage(@Param("targetType") String targetType, @Param("targetId") long targetId,
                                     @Param("limit") int limit, @Param("offset") long offset);

    /** 与公开分页相同条件的总数。 */
    long countPublic(@Param("targetType") String targetType, @Param("targetId") long targetId);

    /** 管理端分页，可见性必填，作品类型和作品名称可选。 */
    List<AdminRow> selectAdminPage(@Param("targetType") String targetType,
                                   @Param("targetName") String targetName,
                                   @Param("visibility") String visibility,
                                   @Param("limit") int limit, @Param("offset") long offset);

    /** 与管理端分页相同条件的总数。 */
    long countAdmin(@Param("targetType") String targetType,
                    @Param("targetName") String targetName,
                    @Param("visibility") String visibility);

    /** 隐藏评论，保留记录；不存在时影响行数为 0。 */
    int hide(@Param("id") long id);

    /** 作者删除本人评论；非作者或不存在时影响行数为 0。 */
    int deleteOwn(@Param("id") long id, @Param("authorId") long authorId);

    /** 读取可点赞评论所属作品；隐藏评论或作者禁用时无结果。 */
    LikeTargetRow selectLikeTarget(@Param("id") long id);

    /** 原子增加点赞总数并返回新值；评论不可见时无结果。 */
    Integer incrementLike(@Param("id") long id);

    /** 原子减少点赞总数并返回新值，最低为 0；评论不可见时无结果。 */
    Integer decrementLike(@Param("id") long id);

    /** 读取可见评论的当前点赞总数，用于重复请求返回最新值。 */
    Integer selectLikeCount(@Param("id") long id);

    /** 公开行投影。 */
    record PublicRow(Long id, Long authorId, String username, String nickname, String avatarUrl,
                     String content, LocalDateTime createdAt, int likeCount) { }

    /** 管理端行投影，额外包含作品名称和可见性。 */
    record AdminRow(Long id, String targetType, String targetName, String visibility,
                    String username, String nickname, String avatarUrl, String content,
                    LocalDateTime createdAt) { }

    /** 可点赞评论的作品定位。 */
    record LikeTargetRow(String targetType, Long targetId) { }
}
