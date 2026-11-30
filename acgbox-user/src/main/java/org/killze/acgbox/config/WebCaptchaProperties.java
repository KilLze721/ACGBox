package org.killze.acgbox.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** 公开站本地滑块验证开关，默认关闭。 */
@Getter
@Setter
@Component
@ConfigurationProperties("web-auth.captcha")
public class WebCaptchaProperties {
    private boolean enabled;
}
