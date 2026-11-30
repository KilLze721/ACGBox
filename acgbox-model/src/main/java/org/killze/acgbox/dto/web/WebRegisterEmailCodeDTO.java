package org.killze.acgbox.dto.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

/**
 * 公开站注册验证码发送数据传输对象。
 */
@Data
public class WebRegisterEmailCodeDTO {

    /**
     * 注册邮箱，去除首尾空格后按原始大小写精确匹配。
     */
    @NotBlank(message = "注册邮箱不能为空")
    @Email(message = "邮箱格式不正确")
    @Size(max = 254, message = "邮箱长度不能超过 254 个字符")
    private String email;

    /** ACGBox 签发的单次滑块票据，按业务用途校验和消费。 */
    @ToString.Exclude
    private String captchaTicket;

    /** 校验邮箱格式前去除首尾空格，不转换大小写。 */
    public void setEmail(String email) {
        this.email = email == null ? null : email.trim();
    }
}
