package org.killze.acgbox.service;

import org.killze.acgbox.dto.web.WebCaptchaVerifyDTO;
import org.killze.acgbox.service.impl.PasswordLoginTiming;
import org.killze.acgbox.vo.web.WebCaptchaChallengeVO;
import org.killze.acgbox.vo.web.WebCaptchaConfigVO;
import org.killze.acgbox.vo.web.WebCaptchaTicketVO;

import java.util.function.Supplier;

/** 公开站服务端验票以及按精确邮箱记录密码挑战状态。 */
public interface WebCaptchaService {

    /** 场景由端点固定选择，不能由客户端指定。 */
    enum Action { REGISTER_CODE, LOGIN_CODE, PASSWORD_RETRY, LOGIN_CODE_RETRY, REGISTER_CODE_RETRY }

    WebCaptchaConfigVO config();

    boolean enabled();

    WebCaptchaChallengeVO challenge(String scene);

    WebCaptchaTicketVO exchange(WebCaptchaVerifyDTO request);

    void verify(Action action, String ticket);

    <T> T passwordAttempt(String email, String ticket, Supplier<T> authenticate);

    <T> T passwordAttempt(String email, String ticket, Supplier<T> authenticate, PasswordLoginTiming timing);

    <T> T emailCodeAttempt(String email, String ticket, Supplier<T> authenticate);

    <T> T registerAttempt(String email, String ticket, Supplier<T> register);
}
