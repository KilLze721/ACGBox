package org.killze.acgbox.vo.web;

/** 本人资料展示结果，不返回完整邮箱、认证凭据或其他账号信息。 */
public record WebAccountProfileVO(String username, String nickname, String bio, String avatarUrl,
                                  String maskedEmail, boolean emailVerified) { }
