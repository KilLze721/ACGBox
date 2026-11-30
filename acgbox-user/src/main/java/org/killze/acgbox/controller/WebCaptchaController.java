package org.killze.acgbox.controller;

import org.killze.acgbox.dto.web.WebCaptchaVerifyDTO;
import org.killze.acgbox.result.Result;
import org.killze.acgbox.service.impl.WebCaptchaService;
import org.killze.acgbox.vo.web.WebCaptchaConfigVO;
import org.killze.acgbox.vo.web.WebCaptchaChallengeVO;
import org.killze.acgbox.vo.web.WebCaptchaTicketVO;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 公开站滑块配置、取图和验码入口。 */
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

    /** 单次挑战不可缓存，客户端按用途重新获取。 */
    @GetMapping("/web/auth/captcha/challenge")
    public ResponseEntity<Result<WebCaptchaChallengeVO>> challenge(@RequestParam(required = false) String scene) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Result.success(captchaService.challenge(scene)));
    }

    /** 校验 SDK 原生轨迹，并发放一次性业务票据。 */
    @PostMapping("/web/auth/captcha/verify")
    public Result<WebCaptchaTicketVO> verify(@RequestBody(required = false) WebCaptchaVerifyDTO payload) {
        return Result.success(captchaService.exchange(payload));
    }
}
