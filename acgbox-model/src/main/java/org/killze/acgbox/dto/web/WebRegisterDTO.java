package org.killze.acgbox.dto.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

/**
 * 公开站邮箱注册数据传输对象。
 *
 * 只接收邮箱、验证码和密码；账号 ID、用户名、角色等字段由服务端生成，
 * 客户端额外传入的同名字段不会生效。
 */
@Data
public class WebRegisterDTO {

    /**
     * 注册邮箱，去除首尾空格后按原始大小写精确匹配。
     */
    @NotBlank(message = "注册邮箱不能为空")
    @Email(message = "邮箱格式不正确")
    @Size(max = 254, message = "邮箱长度不能超过 254 个字符")
    private String email;

    /**
     * 注册验证码，6 位半角数字。
     */
    @ToString.Exclude
    private String verificationCode;

    /**
     * 注册密码，按 BCrypt 规则校验，最长 72 个 UTF-8 字节。
     */
    @NotBlank(message = "密码不能为空")
    @ToString.Exclude
    private String password;

    /** 注册验码失败后的单次滑块票据，首次提交不需要提供。 */
    @ToString.Exclude
    private String captchaTicket;

    /** 校验邮箱格式前去除首尾空格，不转换大小写。 */
    public void setEmail(String email) {
        this.email = email == null ? null : email.trim();
    }
}
