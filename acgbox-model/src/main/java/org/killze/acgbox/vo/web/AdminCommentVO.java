package org.killze.acgbox.vo.web;

import java.time.LocalDateTime;

/** 管理端评论行：在公开行字段之外增加作品定位和可见性。 */
public record AdminCommentVO(String id, String authorId, String targetType, Long targetId,
                             String visibility, String username, String nickname, String avatarUrl,
                             String content, LocalDateTime createdAt) { }
