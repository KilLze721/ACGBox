package org.killze.acgbox.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.time.Duration;

/**
 * 管理端与用户端共享搜索连接配置；目录查询暂不调用搜索服务。
 */
@Configuration(proxyBeanMethods = false)
public class MeilisearchConfig {
    private static final String API_KEY_PROPERTY = "search.meilisearch.api-key";

    /**
     * 配置业务 Key 后才创建客户端，启动时不探测服务或索引。
     */
    @Bean
    @Conditional(HasApiKey.class)
    public MeilisearchConnection meilisearchConnection(@Value("${search.meilisearch.url}") String url,
                                                       @Value("${" + API_KEY_PROPERTY + "}") String apiKey,
                                                       @Value("${search.meilisearch.index}") String index) {
        URI endpoint = parseEndpoint(url);
        if (!index.matches("[A-Za-z0-9_-]+")) {
            throw new IllegalStateException("search.meilisearch.index 只能包含字母、数字、下划线和连字符");
        }

        // 不跟随重定向，避免把认证头带到其他服务。
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        RestClient restClient = RestClient.builder()
                .baseUrl(endpoint.toString())
                .requestFactory(requestFactory)
                .defaultHeaders(headers -> headers.setBearerAuth(apiKey.strip()))
                .build();
        return new MeilisearchConnection(restClient, index);
    }

    /**
     * 基址只允许 HTTP(S)，不允许混入账户或查询参数，报错不回显原值。
     */
    private URI parseEndpoint(String url) {
        String message = "search.meilisearch.url 必须是有效的 HTTP(S) 基址，且不带用户信息、查询参数或片段";
        URI endpoint;
        try {
            endpoint = new URI(url.strip());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(message);
        }
        if (!("http".equalsIgnoreCase(endpoint.getScheme()) || "https".equalsIgnoreCase(endpoint.getScheme()))
                || endpoint.getHost() == null || endpoint.getRawUserInfo() != null
                || endpoint.getRawQuery() != null || endpoint.getRawFragment() != null) {
            throw new IllegalStateException(message);
        }
        return endpoint;
    }

    /** 空串、纯空白和未设置的 Key 都不启用搜索连接。 */
    static class HasApiKey implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            return StringUtils.hasText(context.getEnvironment().getProperty(API_KEY_PROPERTY));
        }
    }

    /** 提供已配置的 HTTP 客户端和目标索引，不将业务 Key 作为可读取字段暴露。 */
    public record MeilisearchConnection(RestClient restClient, String index) {
    }
}
