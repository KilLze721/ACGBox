package org.killze.acgbox.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.killze.acgbox.dto.web.WebRegisterDTO;
import org.killze.acgbox.dto.web.WebRegisterEmailCodeDTO;
import org.killze.acgbox.result.Result;
import org.killze.acgbox.service.WebRegisterService;
import org.killze.acgbox.service.impl.WebCaptchaService;
import org.killze.acgbox.vo.user.LoginVO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公开站邮箱注册控制器，仅开放发送验证码和提交注册两个匿名入口。
 */
@RestController
@RequestMapping("/web/register")
@Slf4j
public class WebRegisterController {

    @Autowired
    private WebRegisterService webRegisterService;

    @Autowired
    private WebCaptchaService webCaptchaService;

    /**
     * 发送注册验证码，来源取服务端连接的远端地址，不读取客户端转发头。
     */
    @PostMapping("/email-code/send")
    public Result<Void> sendRegisterEmailCode(@Valid @RequestBody WebRegisterEmailCodeDTO registerDTO,
                                              HttpServletRequest request) {
        String source = request.getRemoteAddr();
        webCaptchaService.verify(WebCaptchaService.Action.REGISTER_CODE, registerDTO.getCaptchaTicket());
        webRegisterService.sendEmailCode(registerDTO, source);
        return Result.success();
    }

    /**
     * 使用邮箱验证码注册普通账号，成功后直接返回公开站登录信息。
     */
    @PostMapping
    public Result<LoginVO> register(@Valid @RequestBody WebRegisterDTO registerDTO) {
        log.info("公开站邮箱注册");
        return Result.success(webCaptchaService.registerAttempt(registerDTO.getEmail(), registerDTO.getCaptchaTicket(),
                () -> webRegisterService.register(registerDTO)));
    }
}
