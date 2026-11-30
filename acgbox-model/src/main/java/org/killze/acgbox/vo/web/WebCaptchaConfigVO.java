package org.killze.acgbox.vo.web;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 公开站人机验证配置响应，不包含服务端密钥。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WebCaptchaConfigVO(boolean enabled, SceneIds sceneIds) {
    /** 供前端为相应操作打开腾讯云验证码的公开应用 ID。 */
    public record SceneIds(String registerCode, String loginCode, String passwordRetry) { }
}
