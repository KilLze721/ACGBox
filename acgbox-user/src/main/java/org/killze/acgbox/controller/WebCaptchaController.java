package org.killze.acgbox.controller;

import org.killze.acgbox.result.Result;
import org.killze.acgbox.service.impl.WebCaptchaService;
import org.killze.acgbox.vo.web.WebCaptchaConfigVO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 前端加载公开的人机验证开关及应用 ID。 */
@RestController
public class WebCaptchaController {
    private final WebCaptchaService captchaService;

    public WebCaptchaController(WebCaptchaService captchaService) {
        this.captchaService = captchaService;
    }

    @GetMapping("/web/auth/captcha-config")
    public Result<WebCaptchaConfigVO> captchaConfig() {
        return Result.success(captchaService.config());
    }
}
