package org.killze.acgbox.controller;

import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.killze.acgbox.dto.web.WebLoginEmailCodeDTO;
import org.killze.acgbox.dto.web.WebLoginEmailPasswordDTO;
import org.killze.acgbox.result.Result;
import org.killze.acgbox.service.WebLoginService;
import org.killze.acgbox.vo.user.LoginVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公开站登录控制器，仅开放已有普通用户账号的邮箱密码和邮箱验证码登录。
 */
@RestController
@RequestMapping("/web/login")
@Slf4j
public class WebLoginController {

    @Autowired
    private WebLoginService webLoginService;

    /**
     * 邮箱密码登录。
     */
    @PostMapping("/email-password")
    public Result<LoginVO> loginByEmailPassword(@Valid @RequestBody WebLoginEmailPasswordDTO loginDTO) {
        log.info("公开站邮箱密码登录");
        return Result.success(webLoginService.loginByEmailPassword(loginDTO));
    }

    /**
     * 发送公开站邮箱登录验证码，不在日志中记录邮箱或验证码。
     */
    @PostMapping("/email-code/send")
    public Result<Void> sendLoginEmailCode(@Valid @RequestBody WebLoginEmailCodeDTO loginDTO) {
        webLoginService.sendLoginEmailCode(loginDTO);
        return Result.success();
    }

    /**
     * 邮箱验证码登录，不需要密码，也不会自动创建账号。
     */
    @PostMapping("/email-code")
    public Result<LoginVO> loginByEmailCode(@Valid @RequestBody WebLoginEmailCodeDTO loginDTO) {
        log.info("公开站邮箱验证码登录");
        return Result.success(webLoginService.loginByEmailCode(loginDTO));
    }
}
