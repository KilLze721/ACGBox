package org.killze.acgbox.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.BeansException;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * JWT 受众配置测试：公开站受众必须与管理端 audience 不同，相同则启动失败。
 */
class JwtConfigTests {

    private static final String SECRET = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";

    @Test
    void shouldFailStartupWhenWebAudienceEqualsManagementAudience() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            addJwtProperties(context, "acgbox-admin");
            context.register(JwtConfig.class);

            assertThrows(BeansException.class, context::refresh);
        }
    }

    @Test
    void shouldStartWithSeparateAudiences() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            addJwtProperties(context, "acgbox-web");
            context.register(JwtConfig.class);

            context.refresh();

            assertNotNull(context.getBean(JwtDecoder.class));
        }
    }

    private void addJwtProperties(AnnotationConfigApplicationContext context, String webAudience) {
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("jwt-config-test", Map.of(
                "jwt.secret", SECRET,
                "jwt.issuer", "acgbox-admin",
                "jwt.audience", "acgbox-admin",
                "jwt.web-audience", webAudience
        )));
    }
}
