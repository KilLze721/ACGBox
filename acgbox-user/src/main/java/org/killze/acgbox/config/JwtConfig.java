package org.killze.acgbox.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.util.Base64;

@Configuration
public class JwtConfig {

    /** 管理端令牌受众，只由管理端解码器接受。 */
    @Value("${jwt.audience}")
    private String audience;

    /** 公开站令牌受众，管理端解码器不接受。 */
    @Value("${jwt.web-audience:acgbox-web}")
    private String webAudience;

    /**
     * 管理端与公开站必须使用不同受众，配置相同会导致隔离失效，启动时直接失败。
     */
    @PostConstruct
    void validateAudiences() {
        if (audience.equals(webAudience)) {
            throw new IllegalStateException("公开站 JWT 受众不能与管理端 audience 相同");
        }
    }

    /** 配置签名密钥，将环境变量中的 Base64 文本解码为密钥字节。 */
    @Bean
    public SecretKey secretKey(@Value("${jwt.secret}") String secret) {
        byte[] keyBytes = Base64.getDecoder().decode(secret);
        if (keyBytes.length < 32) {
            throw new IllegalArgumentException("JWT 签名密钥至少需要 32 字节");
        }
        return new SecretKeySpec(keyBytes, "HmacSHA256");
    }

    /** 配置 JWT 编码器，管理端与公开站共用同一签名密钥，使用目标不同。 */
    @Bean
    public JwtEncoder jwtEncoder(SecretKey secretKey) {
        return NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    /**
     * 配置管理端 JWT 解码器，校验签名、有效期、签发方和 jwt.audience。
     *
     * 公开站令牌的 audience 为 jwt.web-audience，在本解码器校验时即被拒绝，
     * 不会进入权限映射，也不会被当成管理凭证。
     */
    @Bean
    @Primary
    public JwtDecoder jwtDecoder(
            SecretKey secretKey,
            @Value("${jwt.issuer}") String issuer,
            @Value("${jwt.audience}") String audience) {
        return buildDecoder(secretKey, issuer, audience);
    }

    /** 供本人资料认证链显式使用，不替代管理端默认解码器。 */
    @Bean
    public JwtDecoder webJwtDecoder(SecretKey secretKey, @Value("${jwt.issuer}") String issuer) {
        return buildDecoder(secretKey, issuer, webAudience);
    }

    private JwtDecoder buildDecoder(SecretKey secretKey, String issuer, String audience) {
        NimbusJwtDecoder jwtDecoder = NimbusJwtDecoder.withSecretKey(secretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        jwtDecoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(issuer),
                new JwtAudienceValidator(audience)
        ));
        return jwtDecoder;
    }
}
