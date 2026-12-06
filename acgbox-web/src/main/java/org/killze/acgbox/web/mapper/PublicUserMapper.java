package org.killze.acgbox.web.mapper;

import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 公开个人主页与收藏列表读取。
 *
 * 账号资料只取公开白名单；收藏列表把动画、书籍和公开状态统一到一张结果集，
 * 行与总数共用同一组过滤条件，私密判断由服务层在查询条目前完成。
 */
public interface PublicUserMapper {

    /** 读取启用账号的公开资料；没有资料行时昵称、头像和简介为空。 */
    ProfileRow selectProfile(@Param("userId") long userId);

    /** 读取收藏列表可见性；没有资料行时返回 null，由调用方按私密处理。 */
    Boolean selectCollectionPublic(@Param("userId") long userId);

    /** 按收藏时间倒序分页读取；publicOnly 为 true 时只返回当前公开且有主表记录的作品。 */
    List<CollectionListRow> selectCollections(@Param("userId") long userId,
                                              @Param("targetType") String targetType,
                                              @Param("status") String status,
                                              @Param("publicOnly") boolean publicOnly,
                                              @Param("limit") int limit,
                                              @Param("offset") long offset);

    /** 与列表使用相同过滤条件计数，保证总数和条目一致。 */
    long countCollections(@Param("userId") long userId,
                          @Param("targetType") String targetType,
                          @Param("status") String status,
                          @Param("publicOnly") boolean publicOnly);

    /** 公开主页资料白名单。 */
    record ProfileRow(String username, String nickname, String avatarUrl, String bio) { }

    /** 收藏列表投影，available 为 false 时名称与封面由 SQL 置空。 */
    record CollectionListRow(String targetType, Long targetId, String name, String coverUrl,
                             String status, Integer rating, LocalDateTime createdAt, boolean available) { }
}
