package org.killze.acgbox.vo.web;

/** 评论点赞结果：总数来自 PostgreSQL，likedByMe 表示本次操作后的当前账号状态。 */
public record CommentLikeVO(long likeCount, boolean likedByMe) { }
