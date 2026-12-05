package org.killze.acgbox.dto.web;

/** 本人资料提交的三个文本表单字段，不接收账号 ID 或图片 URL。 */
public record WebAccountProfileDTO(String nickname, String bio, String avatarAction) { }
