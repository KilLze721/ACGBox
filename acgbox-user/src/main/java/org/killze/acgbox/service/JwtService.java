package org.killze.acgbox.service;

import org.killze.acgbox.entity.user.UserAccount;

/** JWT 签发服务接口。 */
public interface JwtService {

    /** 为已通过登录校验的账号生成管理端登录令牌。 */
    String createToken(UserAccount userAccount);

    /**
     * 为已通过公开站登录校验的账号生成公开站令牌。
     *
     * 与管理端令牌共用签发者和声明，但 audience 为 jwt.web-audience；
     * 管理端解码器只接受 jwt.audience，因此该令牌不能用于管理接口。
     */
    String createWebToken(UserAccount userAccount);
}
