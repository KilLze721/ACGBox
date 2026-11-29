package org.killze.acgbox.service;

import org.killze.acgbox.dto.web.WebLoginEmailCodeDTO;
import org.killze.acgbox.dto.web.WebLoginEmailPasswordDTO;
import org.killze.acgbox.vo.user.LoginVO;

/**
 * 公开站登录服务接口，处理已有 USER、EDITOR、ADMIN 账号的邮箱密码和邮箱验证码登录。
 *
 * 登录成功签发公开站令牌，其 audience 为 jwt.web-audience，不能用于管理端接口。
 */
public interface WebLoginService {

    /**
     * 使用邮箱和密码登录公开站，返回账号真实角色。
     *
     * @param loginDTO 登录信息
     * @return 登录信息
     */
    LoginVO loginByEmailPassword(WebLoginEmailPasswordDTO loginDTO);

    /**
     * 向符合公开站登录条件的邮箱发送验证码，不开放注册。
     *
     * @param loginDTO 邮箱验证码登录信息，发送时不需要验证码
     */
    void sendLoginEmailCode(WebLoginEmailCodeDTO loginDTO);

    /**
     * 校验并一次性消费公开站登录验证码，成功后签发公开站令牌。
     *
     * @param loginDTO 邮箱验证码登录信息
     * @return 登录信息
     */
    LoginVO loginByEmailCode(WebLoginEmailCodeDTO loginDTO);
}
