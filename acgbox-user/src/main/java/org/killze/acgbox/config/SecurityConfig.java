package org.killze.acgbox.config;

import org.killze.acgbox.mapper.UserAccountMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;

/**
 * Spring Security 安全配置类。
 *
 * 由启动类通过 @Import 引入，统一配置请求访问权限、登录方式和 CSRF 防护规则。
 */
@Configuration
public class SecurityConfig {

    /** 公开站本人资料、收藏可见性与收藏读写路径接受公开站 JWT，其他路径不在此链内。 */
    @Bean
    @Order(1)
    public SecurityFilterChain webProfileSecurityFilterChain(HttpSecurity http, UserAccountMapper userAccountMapper,
                                                             @Qualifier("webJwtDecoder") JwtDecoder webJwtDecoder) throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        http.securityMatcher(new OrRequestMatcher(paths.matcher(HttpMethod.GET, "/web/account/profile"),
                        paths.matcher(HttpMethod.POST, "/web/account/profile"),
                        paths.matcher(HttpMethod.GET, "/web/account/collection-visibility"),
                        paths.matcher(HttpMethod.POST, "/web/account/collection-visibility"),
                        paths.matcher(HttpMethod.GET, "/web/account/collection"),
                        paths.matcher(HttpMethod.POST, "/web/account/collection/status"),
                        paths.matcher(HttpMethod.POST, "/web/account/collection/rating"),
                        paths.matcher(HttpMethod.GET, "/web/account/collections"),
                        paths.matcher(HttpMethod.POST, "/web/account/collection/save"),
                        paths.matcher(HttpMethod.POST, "/web/account/comments"),
                        paths.matcher(HttpMethod.DELETE, "/web/account/comments/{commentId}"),
                        paths.matcher(HttpMethod.PUT, "/web/account/comments/{commentId}/like")))
                .authorizeHttpRequests(authorize -> authorize.anyRequest().hasAnyRole("USER", "EDITOR", "ADMIN"))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .oauth2ResourceServer(resourceServer -> resourceServer.jwt(jwt -> jwt.decoder(webJwtDecoder)
                        .jwtAuthenticationConverter(accountAuthorities(userAccountMapper))));
        return http.build();
    }

    /**
     * 游客个人主页和公开收藏列表只按公开视角返回。
     *
     * 本链不配置资源服务器，请求携带的 Bearer 令牌不会被解析，
     * 因此即使传入本人或管理端令牌也不会获得本人视角或额外权限。
     */
    @Bean
    @Order(2)
    public SecurityFilterChain publicUserSecurityFilterChain(HttpSecurity http) throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        http.securityMatcher(new OrRequestMatcher(
                        paths.matcher(HttpMethod.GET, "/web/users/{userId}/profile"),
                        paths.matcher(HttpMethod.GET, "/web/users/{userId}/collections")))
                .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable());
        return http.build();
    }

    /**
     * 公开目录允许游客访问，但携带公开站 JWT 时解析当前账号，用于个人收藏筛选和状态字段。
     *
     * 无令牌按游客处理；令牌无效仍由资源服务器返回 401，不降级为游客。
     */
    @Bean
    @Order(3)
    public SecurityFilterChain webCatalogSecurityFilterChain(HttpSecurity http, UserAccountMapper userAccountMapper,
                                                             @Qualifier("webJwtDecoder") JwtDecoder webJwtDecoder) throws Exception {
        var paths = PathPatternRequestMatcher.withDefaults();
        http.securityMatcher(new OrRequestMatcher(
                        paths.matcher(HttpMethod.GET, "/web/anime/page"),
                        paths.matcher(HttpMethod.GET, "/web/book/page"),
                        paths.matcher(HttpMethod.GET, "/web/catalog/comments")))
                .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .oauth2ResourceServer(resourceServer -> resourceServer.jwt(jwt -> jwt.decoder(webJwtDecoder)
                        .jwtAuthenticationConverter(accountAuthorities(userAccountMapper))));
        return http.build();
    }

    /**
     * 配置并注册安全过滤器链，在请求进入控制器前执行安全检查。
     *
     * @param http HTTP 安全配置对象
     * @param userAccountMapper 用户账号数据访问接口
     * @return 安全过滤器链
     * @throws Exception 构建安全过滤器链时发生的异常
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, UserAccountMapper userAccountMapper) throws Exception {
        // 校验数据库中的账号状态和令牌版本，再使用 JWT 中的角色生成权限。
        JwtAuthenticationConverter jwtAuthenticationConverter = accountAuthorities(userAccountMapper);

        // 仅用户端目录读取入口、社区评分、管理端登录入口和公开站登录入口允许匿名访问。
        http.authorizeHttpRequests(authorize -> authorize
                .requestMatchers(HttpMethod.GET, "/web/anime/page", "/web/book/page",
                        "/web/anime/filters", "/web/book/filters",
                        "/web/anime/detail/{id}", "/web/book/detail/{id}",
                        "/web/catalog/rating-summary",
                        "/web/auth/captcha-config", "/web/auth/captcha/challenge").permitAll()
                .requestMatchers(HttpMethod.POST, "/web/auth/captcha/verify").permitAll()
                .requestMatchers(HttpMethod.POST,
                        "/admin/login/username",
                        "/admin/login/email-password",
                        "/admin/login/email-code/send",
                        "/admin/login/email-code").permitAll()
                // 公开站只开放这三个登录入口，其他 /web/** 路径不因此获得匿名权限。
                .requestMatchers(HttpMethod.POST,
                        "/web/login/email-password",
                        "/web/login/email-code/send",
                        "/web/login/email-code").permitAll()
                // 公开站注册只开放这两个入口，其他 /web/** 路径不因此获得匿名权限。
                .requestMatchers(HttpMethod.POST,
                        "/web/register/email-code/send",
                        "/web/register").permitAll()
                .requestMatchers("/admin/users/**").hasRole("ADMIN")
                .requestMatchers("/admin/system/**").hasRole("ADMIN")
                .requestMatchers("/admin/comments", "/admin/comments/**").hasAnyRole("ADMIN", "EDITOR")
                .anyRequest().hasAnyRole("ADMIN", "EDITOR")
        );

        // 关闭表单登录、HTTP Basic 和 CSRF，使用无状态认证。
        http.formLogin(form -> form.disable());
        http.httpBasic(basic -> basic.disable());
        http.csrf(csrf -> csrf.disable());
        http.sessionManagement(session -> session
                .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
        );

        // 启用 JWT 请求认证，并应用角色转换规则。
        http.oauth2ResourceServer(resourceServer -> resourceServer
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
        );

        return http.build();
    }

    /** 两端的签名受众不同，但账号启用状态、版本和角色检查一致。 */
    private JwtAuthenticationConverter accountAuthorities(UserAccountMapper mapper) {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new JwtAccountAuthoritiesConverter(mapper));
        return converter;
    }

    /**
     * 配置密码编码器，用于生成密码哈希和校验登录密码。
     *
     * @return 密码编码器
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
