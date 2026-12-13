package org.killze.acgbox.service.impl;

import org.killze.acgbox.search.Document;
import org.killze.acgbox.config.MeilisearchConfig.MeilisearchConnection;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 只操作配置指定的目标及本次任务独占的临时索引。提交成功不等于执行成功。 */
final class SearchIndexClient {
    private final RestClient http;
    private final String target;
    private final String temporary;
    private Long swapUid;

    SearchIndexClient(MeilisearchConnection connection, String taskId) {
        http = connection.restClient();
        target = connection.index();
        temporary = target + "_rebuild_" + taskId;
    }

    /** 临时索引先设置检索优先顺序，正式索引只在首次缺失时创建。 */
    void prepare() {
        create(temporary);
        submit(HttpMethod.PATCH, "/indexes/" + temporary + "/settings", Map.of(
                "searchableAttributes", List.of("title", "aliases", "series", "persons", "companies",
                        "tags", "pinyin", "initials", "titleNgram", "description"),
                "filterableAttributes", List.of("workType", "typeName", "year")));
        try {
            http.get().uri("/indexes/{index}", target).retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() != 404) {
                throw e;
            }
            create(target);
        }
    }

    private void create(String index) {
        submit(HttpMethod.POST, "/indexes", Map.of("uid", index, "primaryKey", "id"));
    }

    void write(List<Document> documents) {
        submit(HttpMethod.POST, "/indexes/" + temporary + "/documents", documents);
    }

    void remove(List<String> ids) {
        submit(HttpMethod.POST, "/indexes/" + temporary + "/documents/delete-batch", ids);
    }

    void cleanup() {
        submit(HttpMethod.DELETE, "/indexes/" + temporary, null);
    }

    /** 交换只提交一次；响应丢失时按唯一临时索引找回原任务，绝不重放交换。 */
    boolean swap() {
        try {
            swapUid = enqueue(HttpMethod.POST, "/swap-indexes", List.of(Map.of("indexes", List.of(target, temporary))));
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().is4xxClientError() && e.getStatusCode().value() != 408) {
                throw new Rejected();
            }
            return false;
        } catch (RestClientException | IllegalStateException e) {
            return false;
        }
        try {
            return await(swapUid, Duration.ofSeconds(4));
        } catch (RestClientException e) {
            // 查询被拒绝不能推断交换失败。
            return false;
        }
    }

    /** 核对唯一交换记录，未知结果必须保留两个索引。 */
    boolean confirmSwap() {
        if (swapUid != null) {
            return terminal(http.get().uri("/tasks/{uid}", swapUid).retrieve().body(JsonNode.class));
        }
        var tasks = http.get().uri("/tasks?types=indexSwap&indexUids={index}", temporary)
                .retrieve().body(JsonNode.class);
        for (var task : tasks.path("results")) {
            for (var swap : task.path("details").path("swaps")) {
                var indexes = swap.path("indexes");
                if (indexes.size() == 2 && List.of(indexes.path(0).asString(""), indexes.path(1).asString(""))
                        .containsAll(List.of(target, temporary))) {
                    return terminal(task);
                }
            }
        }
        return false;
    }

    private void submit(HttpMethod method, String path, Object body) {
        if (!await(enqueue(method, path, body), Duration.ofMinutes(2))) {
            throw new IllegalStateException("搜索任务等待超时");
        }
    }

    private long enqueue(HttpMethod method, String path, Object body) {
        var request = http.method(method).uri(path);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        var response = request.retrieve().body(JsonNode.class);
        if (response == null || !response.path("taskUid").isIntegralNumber()) {
            throw new IllegalStateException("缺少搜索任务编号");
        }
        return response.path("taskUid").asLong();
    }

    private boolean await(long uid, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        do {
            var task = http.get().uri("/tasks/{uid}", uid).retrieve().body(JsonNode.class);
            if (task != null && terminal(task)) {
                return true;
            }
            try {
                TimeUnit.MILLISECONDS.sleep(150);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("重建中断");
            }
        } while (System.nanoTime() < deadline);
        return false;
    }

    private boolean terminal(JsonNode task) {
        if (task == null) {
            return false;
        }
        return switch (task.path("status").asString("")) {
            case "succeeded" -> true;
            case "failed", "canceled" -> throw new Rejected();
            default -> false;
        };
    }

    /** 明确失败与网络中断分开处理，不向管理页面转发搜索服务的响应体。 */
    static class Rejected extends RuntimeException {}
}
