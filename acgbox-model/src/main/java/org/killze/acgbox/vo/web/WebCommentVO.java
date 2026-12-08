package org.killze.acgbox.vo.web;

import java.time.LocalDateTime;

/**
 * 公开评论行：id、authorId 用十进制字符串保留 bigint 精度，
 * 不返回邮箱、角色或其他账号信息。
 */
public record WebCommentVO(String id, String authorId, String username, String nickname,
                           String avatarUrl, String content, LocalDateTime createdAt,
                           int likeCount, Boolean likedByMe) { }
