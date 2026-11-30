package org.killze.acgbox.dto.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 公开站注册验证码发送数据传输对象。
 */
@Data
public class WebRegisterEmailCodeDTO {

    /**
     * 注册邮箱，服务层去除首尾空格后按大小写不敏感唯一保存。
     */
    @NotBlank(message = "注册邮箱不能为空")
    @Email(message = "邮箱格式不正确")
    @Size(max = 254, message = "邮箱长度不能超过 254 个字符")
    private String email;
}
