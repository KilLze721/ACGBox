package org.killze.acgbox.web.service.impl;

import org.killze.acgbox.config.MeilisearchConfig.MeilisearchConnection;
import org.killze.acgbox.exception.BusinessException;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/** 目录只取同类作品的有序编号，不使用索引中的展示资料或总数。 */
final class CatalogSearch {
    // 多取一个编号探测溢出，避免按搜索引擎截断后的数量分页。
    private static final int LIMIT = 10_001;

    /** 无连接或搜索异常返回 null，正常零命中返回空串。 */
    static String candidates(MeilisearchConnection connection, boolean anime, String keyword) {
        if (connection == null || keyword.isEmpty()) {
            return null;
        }
        try {
            var http = connection.restClient();
            String path = "/indexes/" + connection.index();
            // 旧索引可能仍使用默认的 1000 条上限，不能假定重建已完成。
            var settings = http.get().uri(path + "/settings/pagination").retrieve().body(JsonNode.class);
            int limit = settings == null ? 0 : Math.min(LIMIT, settings.path("maxTotalHits").asInt(0));
            if (limit <= 0) {
                return null;
            }
            var result = http.post().uri(path + "/search").body(Map.of(
                    "q", keyword, "filter", "workType = " + (anime ? "anime" : "book"),
                    "attributesToRetrieve", List.of("workId"), "limit", limit))
                    .retrieve().body(JsonNode.class);
            if (result == null || !result.path("hits").isArray()) {
                return null;
            }
            var hits = result.get("hits");
            if (hits.size() >= limit) {
                throw new BusinessException("搜索结果达到索引上限，请使用更具体的关键词");
            }
            // 单个绑定参数传递排名，避免生成大量 SQL 占位符。
            var ids = new StringJoiner(",");
            var seen = new HashSet<Long>();
            for (var hit : hits) {
                var id = hit.path("workId");
                if (!id.isIntegralNumber() || !id.canConvertToLong() || id.asLong() <= 0) {
                    return null;
                }
                if (seen.add(id.asLong())) {
                    ids.add(id.asText());
                }
            }
            return ids.toString();
        } catch (RestClientException e) {
            // 不记录包含关键词、认证信息或响应体的异常。
            return null;
        }
    }
}
