package org.killze.acgbox.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.killze.acgbox.dto.web.WebLoginEmailCodeDTO;
import org.killze.acgbox.dto.web.WebLoginEmailPasswordDTO;
import org.killze.acgbox.result.Result;
import org.killze.acgbox.service.WebLoginService;
import org.killze.acgbox.service.impl.PasswordLoginTiming;
import org.killze.acgbox.service.impl.WebCaptchaService;
import org.killze.acgbox.vo.user.LoginVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公开站登录控制器，开放已有 USER、EDITOR、ADMIN 账号的邮箱密码和邮箱验证码登录。
 *
 * 返回的 role 为账号真实角色，但签发的公开站令牌 audience 为 jwt.web-audience，
 * 不能用于 /admin 或内容管理接口。
 */
@RestController
@RequestMapping("/web/login")
@Slf4j
public class WebLoginController {

    @Autowired
    private WebLoginService webLoginService;

    @Autowired
    private WebCaptchaService webCaptchaService;

    /**
     * 邮箱密码登录。
     *
     * 每个请求输出一条分段耗时汇总，不记录邮箱、密码、票据或异常消息。
     */
    @PostMapping("/email-password")
    public Result<LoginVO> loginByEmailPassword(HttpServletRequest request,
                                                @Valid @RequestBody WebLoginEmailPasswordDTO loginDTO) {
        PasswordLoginTiming timing = (PasswordLoginTiming) request.getAttribute(
                PasswordLoginTimingFilter.REQUEST_ATTRIBUTE);
        if (timing == null) {
            // 未经过计时过滤器时（例如直接调用控制器）仍保持原有登录行为。
            timing = new PasswordLoginTiming();
            timing.captcha(webCaptchaService.enabled());
        }
        try {
            LoginVO loginVO = webCaptchaService.passwordAttempt(loginDTO.getEmail(), loginDTO.getCaptchaTicket(),
                    () -> webLoginService.loginByEmailPassword(loginDTO), timing);
            timing.succeed();
            return Result.success(loginVO);
        } catch (RuntimeException exception) {
            timing.fail(PasswordLoginTiming.Stage.UNKNOWN, exception);
            throw exception;
        }
    }

    /**
     * 发送公开站邮箱登录验证码，不在日志中记录邮箱或验证码。
     */
    @PostMapping("/email-code/send")
    public Result<Void> sendLoginEmailCode(@Valid @RequestBody WebLoginEmailCodeDTO loginDTO) {
        webCaptchaService.verify(WebCaptchaService.Action.LOGIN_CODE, loginDTO.getCaptchaTicket());
        webLoginService.sendLoginEmailCode(loginDTO);
        return Result.success();
    }

    /**
     * 邮箱验证码登录，不需要密码，也不会自动创建账号。
     */
    @PostMapping("/email-code")
    public Result<LoginVO> loginByEmailCode(@Valid @RequestBody WebLoginEmailCodeDTO loginDTO) {
        log.info("公开站邮箱验证码登录");
        return Result.success(webCaptchaService.emailCodeAttempt(loginDTO.getEmail(), loginDTO.getCaptchaTicket(),
                () -> webLoginService.loginByEmailCode(loginDTO)));
    }
}
