package org.killze.acgbox.dto.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.ToString;

/**
 * 公开站邮箱密码登录数据传输对象。
 */
@Data
public class WebLoginEmailPasswordDTO {

    /**
     * 登录邮箱，服务层去除首尾空格后保持字母大小写精确匹配。
     */
    @NotBlank(message = "登录邮箱不能为空")
    @Email(message = "邮箱格式不正确")
    @Size(max = 254, message = "邮箱长度不能超过 254 个字符")
    private String email;

    /**
     * 登录密码，按提交的原值校验，不去除空格也不转换大小写。
     */
    @NotBlank(message = "登录密码不能为空")
    @ToString.Exclude
    private String password;

    /** 腾讯云前端回调票据，须由服务端按动作重新校验。 */
    @ToString.Exclude
    private String captchaTicket;

    /** 与票据成对提交的随机字符串。 */
    @ToString.Exclude
    private String captchaRandstr;

    /** 校验邮箱格式前去除首尾空格，不转换大小写。 */
    public void setEmail(String email) {
        this.email = email == null ? null : email.trim();
    }
}
