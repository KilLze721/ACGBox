package org.killze.acgbox.dto.web;

import java.util.Map;

/** SDK 原生轨迹和挑战 ID；业务用途由服务端根据挑战记录决定。 */
public record WebCaptchaVerifyDTO(String id, Map<String, Object> data) { }
