package org.killze.acgbox.service.impl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

import java.sql.SQLException;

/** 重建错误只记录本地操作名、任务编号和允许公开的分类，不拼接异常消息或远端正文。 */
class SearchRebuildFailure extends RuntimeException {
    private static final Logger log = LoggerFactory.getLogger(SearchRebuildFailure.class);

    SearchRebuildFailure(String safeReason) {
        super(safeReason);
    }

    static String report(String id, String operation, Long uid, Exception cause) {
        String reason = category(cause);
        log.warn("搜索索引重建 taskId={} 操作={} Meili任务号={} 原因={}", id, operation, uid, reason);
        return operation + "失败：" + reason;
    }

    private static String category(Exception cause) {
        if (cause instanceof RestClientResponseException response) {
            return "HTTP " + response.getStatusCode().value() + suffix(code(response));
        }
        if (cause instanceof SearchRebuildFailure failure) {
            return failure.getMessage();
        }
        if (cause instanceof ResourceAccessException) {
            return "搜索服务网络连接异常或超时";
        }
        if (cause instanceof RestClientException) {
            return "搜索服务请求或响应解析异常";
        }
        for (Throwable t = cause; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql) {
                String state = sql.getSQLState();
                return state != null && state.matches("[A-Z0-9]{5}") ? "数据库 SQLSTATE " + state : "数据库 SQL 异常";
            }
        }
        if (cause instanceof DataAccessException || cause instanceof TransactionException) {
            return "数据库访问或事务异常";
        }
        return "重建处理异常";
    }

    /** 代理可能返回 HTML，无法解析时只显示 HTTP 状态。 */
    static String code(RestClientResponseException response) {
        try {
            return code(response.getResponseBodyAs(JsonNode.class));
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    static String code(JsonNode error) {
        String value = error == null ? "" : error.path("code").asString("");
        return switch (value) {
            case "invalid_api_key", "missing_authorization_header", "index_not_found", "index_already_exists",
                    "invalid_index_uid", "invalid_index_primary_key", "invalid_document_id", "missing_document_id",
                    "invalid_settings_searchable_attributes", "invalid_settings_filterable_attributes",
                    "payload_too_large", "task_not_found", "too_many_requests", "internal", "no_space_left_on_device",
                    "invalid_swap_indexes", "invalid_content_type", "malformed_payload", "database_size_limit_reached"
                    -> value;
            default -> "";
        };
    }

    static String suffix(String code) {
        return code.isEmpty() ? "" : " (" + code + ")";
    }
}
