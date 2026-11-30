package org.killze.acgbox.service.impl;

import com.tencentcloudapi.common.CommonClient;
import com.tencentcloudapi.common.CommonRequest;
import com.tencentcloudapi.common.Credential;
import com.tencentcloudapi.common.exception.TencentCloudSDKException;
import com.tencentcloudapi.common.profile.ClientProfile;
import com.tencentcloudapi.common.profile.HttpProfile;
import org.killze.acgbox.config.WebCaptchaProperties;
import org.killze.acgbox.exception.WebAuthException;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 调用固定的腾讯云票据校验 API，签名及 HTTPS 由腾讯云 SDK 处理。 */
@Component
public class TencentCaptchaClient {
    private final JsonMapper json = JsonMapper.builder().build();

    /** 仅接受官方成功码，并拒绝异常响应和未经确认的容灾结果。 */
    public boolean verify(WebCaptchaProperties properties, WebCaptchaProperties.Scene scene,
                          String ticket, String randstr, String source) {
        HttpProfile http = new HttpProfile();
        http.setConnTimeout(3);
        http.setReadTimeout(3);
        http.setWriteTimeout(3);
        ClientProfile profile = new ClientProfile(ClientProfile.SIGN_TC3_256, http);
        CommonClient client = new CommonClient("captcha", "2019-07-22",
                new Credential(properties.getSecretId(), properties.getSecretKey()), "", profile);
        CommonRequest request = new CommonRequest("{}");
        request.set("CaptchaType", 9);
        request.set("CaptchaAppId", scene.getAppId());
        request.set("AppSecretKey", scene.getAppSecret());
        request.set("Ticket", ticket);
        request.set("Randstr", randstr);
        request.set("UserIp", source);
        JsonNode response;
        try {
            response = json.readTree(client.commonRequest(request, "DescribeCaptchaResult")).path("Response");
        } catch (TencentCloudSDKException | RuntimeException exception) {
            // SDK 对个别不完整的云端响应也可能抛出运行时异常，不透传响应或凭据。
            throw WebAuthException.captchaUnavailable();
        }
        JsonNode code = response.path("CaptchaCode");
        if (response.hasNonNull("Error") || !code.isIntegralNumber()) {
            throw WebAuthException.captchaUnavailable();
        }
        JsonNode risk = response.path("EvilLevel");
        return code.canConvertToLong() && code.asLong() == 1
                && (risk.isMissingNode() || risk.isNull() || (risk.isIntegralNumber() && risk.canConvertToLong() && risk.asLong() == 0));
    }
}
