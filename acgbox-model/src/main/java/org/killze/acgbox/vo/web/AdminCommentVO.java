package org.killze.acgbox.vo.web;

import java.time.LocalDateTime;

/** 管理端评论行：包含评论、作品名称、作者展示信息和可见性。 */
public record AdminCommentVO(String id, String targetType, String targetName, String visibility,
                             String username, String nickname, String avatarUrl, String content,
                             LocalDateTime createdAt) { }
