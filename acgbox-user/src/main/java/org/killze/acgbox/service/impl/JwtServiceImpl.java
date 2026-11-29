package org.killze.acgbox.service.impl;

import org.killze.acgbox.entity.user.UserAccount;
import org.killze.acgbox.service.JwtService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/** JWT 签发服务实现类，管理端与公开站按受众区分。 */
@Service
public class JwtServiceImpl implements JwtService {

    @Autowired
    private JwtEncoder jwtEncoder;

    /** JWT 签发者。*/
    @Value("${jwt.issuer}")
    private String issuer;

    /** 管理端 JWT 受众。*/
    @Value("${jwt.audience}")
    private String audience;

    /** 公开站 JWT 受众，默认 acgbox-web。*/
    @Value("${jwt.web-audience:acgbox-web}")
    private String webAudience;

    /** JWT 过期时间。*/
    @Value("${jwt.expiration}")
    private Long expiration;

    /** 为已通过登录校验的账号生成管理端登录令牌。 */
    @Override
    public String createToken(UserAccount userAccount) {
        return createToken(userAccount, audience);
    }

    /** 为已通过公开站登录校验的账号生成公开站令牌。 */
    @Override
    public String createWebToken(UserAccount userAccount) {
        return createToken(userAccount, webAudience);
    }

    /** 两种令牌共用签发者、有效期和账号声明，只有 audience 不同。 */
    private String createToken(UserAccount userAccount, String tokenAudience) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .audience(List.of(tokenAudience))
                .subject(userAccount.getId().toString())
                .issuedAt(now)
                .expiresAt(now.plusSeconds(expiration))
                .claim("role", userAccount.getRole())
                .claim("token_version", userAccount.getTokenVersion())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims))
                .getTokenValue();
    }
}
