package org.killze.acgbox.vo.web;

import java.util.List;

/** 评论分页包装，fixed pageSize 为 20，字段与用户端公开接口约定一致。 */
public record CommentPageVO<T>(List<T> rows, long total, int page, int pageSize, int totalPages) { }
