package org.killze.acgbox.service.impl;

import org.killze.acgbox.search.Document;
import org.killze.acgbox.config.MeilisearchConfig.MeilisearchConnection;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

import java.net.ConnectException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 只操作配置指定的目标及本次任务独占的临时索引。提交成功不等于执行成功。 */
final class SearchIndexClient {
    private final RestClient http;
    private final String target;
    private final String temporary;
    private final String taskId;
    private String operation;
    private Long uid;
    private boolean cleanupNeeded;
    private String swapError;
    private Long swapUid;

    SearchIndexClient(MeilisearchConnection connection, String taskId) {
        http = connection.restClient();
        this.taskId = taskId;
        target = connection.index();
        temporary = target + "_rebuild_" + taskId;
    }

    /** 临时索引先设置检索优先顺序，正式索引只在首次缺失时创建。 */
    void prepare() {
        begin("创建临时索引");
        cleanupNeeded = true;
        try {
            create(temporary);
        } catch (Rejected e) {
            cleanupNeeded = false;
            throw e;
        } catch (RestClientResponseException e) {
            // 只有创建请求本身被明确拒绝才跳过清理，轮询失败不代表未创建。
            if (uid == null && rejected(e)) {
                cleanupNeeded = false;
            }
            throw e;
        } catch (ResourceAccessException e) {
            // 建连失败时请求尚未发出；读取超时则可能已创建，不能直接跳过清理。
            if (uid == null && e.contains(ConnectException.class)) {
                cleanupNeeded = false;
            }
            throw e;
        }
        begin("配置临时索引");
        submit(HttpMethod.PATCH, "/indexes/" + temporary + "/settings", Map.of(
                "searchableAttributes", List.of("title", "aliases", "series", "persons", "companies",
                        "tags", "pinyin", "initials", "titleNgram", "description"),
                "filterableAttributes", List.of("workType", "typeName", "year")));
        begin("查询目标索引");
        try {
            http.get().uri("/indexes/{index}", target).retrieve().toBodilessEntity();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() != 404) {
                throw e;
            }
            begin("创建目标索引");
            create(target);
        }
    }

    private void create(String index) {
        submit(HttpMethod.POST, "/indexes", Map.of("uid", index, "primaryKey", "id"));
    }

    void write(List<Document> documents) {
        begin("写入作品文档");
        submit(HttpMethod.POST, "/indexes/" + temporary + "/documents", documents);
    }

    void remove(List<String> ids) {
        begin("删除失效文档");
        submit(HttpMethod.POST, "/indexes/" + temporary + "/documents/delete-batch", ids);
    }

    /** 恢复旧任务时没有本次进程的创建记录，仍需尝试清理。 */
    String cleanup(boolean recovering) {
        if (!cleanupNeeded && !recovering) {
            return null;
        }
        begin("清理临时索引");
        try {
            submit(HttpMethod.DELETE, "/indexes/" + temporary, null);
            return null;
        } catch (RuntimeException e) {
            if (e instanceof RestClientResponseException response && uid == null
                    && response.getStatusCode().value() == 404
                    && SearchRebuildFailure.code(response).equals("index_not_found")) {
                return null;
            }
            if (e instanceof Rejected rejected && rejected.missing) {
                return null;
            }
            return report(e);
        }
    }

    void begin(String name) {
        operation = name;
        uid = null;
    }

    String report(Exception e) {
        // 已知终态失败属于原操作；只有轮询请求异常才标记为查询任务失败。
        String step = uid != null && e instanceof RestClientException ? operation + "（查询任务）" : operation;
        return SearchRebuildFailure.report(taskId, step, uid, e);
    }

    String swapError() {
        return swapError;
    }

    private boolean rejected(RestClientResponseException e) {
        return e.getStatusCode().is4xxClientError() && e.getStatusCode().value() != 408;
    }

    /** 交换只提交一次；响应丢失时按唯一临时索引找回原任务，绝不重放交换。 */
    boolean swap() {
        begin("提交索引交换");
        try {
            swapUid = enqueue(HttpMethod.POST, "/swap-indexes", List.of(Map.of("indexes", List.of(target, temporary))));
        } catch (RestClientResponseException e) {
            if (rejected(e)) {
                throw new Rejected("HTTP " + e.getStatusCode().value()
                        + SearchRebuildFailure.suffix(SearchRebuildFailure.code(e)), false);
            }
            swapError = report(e);
            return false;
        } catch (RestClientException | SearchRebuildFailure e) {
            swapError = report(e);
            return false;
        }
        try {
            return await(swapUid, Duration.ofSeconds(4));
        } catch (RestClientException e) {
            // 查询被拒绝不能推断交换失败。
            swapError = report(e);
            return false;
        }
    }

    /** 核对唯一交换记录，未知结果必须保留两个索引。 */
    boolean confirmSwap() {
        operation = "核实索引交换";
        uid = swapUid;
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
                    if (task.path("uid").isIntegralNumber()) {
                        uid = task.path("uid").asLong();
                    }
                    return terminal(task);
                }
            }
        }
        return false;
    }

    private void submit(HttpMethod method, String path, Object body) {
        if (!await(enqueue(method, path, body), Duration.ofMinutes(2))) {
            throw new SearchRebuildFailure("搜索任务等待超时");
        }
    }

    private long enqueue(HttpMethod method, String path, Object body) {
        var request = http.method(method).uri(path);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).body(body);
        }
        var response = request.retrieve().body(JsonNode.class);
        if (response == null || !response.path("taskUid").isIntegralNumber()) {
            throw new SearchRebuildFailure("响应缺少搜索任务编号");
        }
        uid = response.path("taskUid").asLong();
        return uid;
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
                throw new SearchRebuildFailure("重建中断");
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
            case "failed", "canceled" -> {
                String code = SearchRebuildFailure.code(task.path("error"));
                boolean canceled = "canceled".equals(task.path("status").asString(""));
                throw new Rejected((canceled ? "搜索任务已取消" : "搜索任务执行失败") + SearchRebuildFailure.suffix(code),
                        !canceled && code.equals("index_not_found"));
            }
            default -> false;
        };
    }

    /** 明确失败与网络中断分开处理，不向管理页面转发搜索服务的响应体。 */
    static class Rejected extends SearchRebuildFailure {
        private final boolean missing;

        private Rejected(String reason, boolean missing) {
            super(reason);
            this.missing = missing;
        }
    }
}
