package org.killze.acgbox.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** 公开站人机验证配置；三个动作分别使用独立的腾讯云验证码应用。 */
@Getter
@Setter
@Component
@ConfigurationProperties("web-auth.captcha")
public class WebCaptchaProperties {
    private boolean enabled;
    private String secretId;
    private String secretKey;
    private Scene registerCode = new Scene();
    private Scene loginCode = new Scene();
    private Scene passwordRetry = new Scene();

    /** 应用 ID 可公开，应用密钥只能由服务端使用。 */
    @Getter
    @Setter
    public static class Scene {
        private Long appId;
        private String appSecret;
    }
}
