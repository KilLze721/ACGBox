package org.killze.acgbox.vo.web;

/** 公开个人主页资料白名单：不返回邮箱、验证状态、角色或其他账号信息。 */
public record WebPublicProfileVO(String username, String nickname, String avatarUrl, String bio) { }
