package org.killze.acgbox.service;

import org.killze.acgbox.dto.web.WebRegisterDTO;
import org.killze.acgbox.dto.web.WebRegisterEmailCodeDTO;
import org.killze.acgbox.vo.user.LoginVO;

/**
 * 公开站邮箱注册服务接口，仅创建新的普通用户账号。
 *
 * 注册成功签发公开站令牌，其 audience 为 jwt.web-audience，不能用于管理端接口。
 */
public interface WebRegisterService {

    /**
     * 发送注册验证码，按邮箱和服务端解析的请求来源限流。
     *
     * @param registerDTO 注册邮箱
     * @param source 服务端解析的请求来源
     */
    void sendEmailCode(WebRegisterEmailCodeDTO registerDTO, String source);

    /**
     * 使用邮箱验证码注册普通账号，成功后返回公开站登录信息。
     *
     * @param registerDTO 注册信息
     * @return 登录信息
     */
    LoginVO register(WebRegisterDTO registerDTO);
}
