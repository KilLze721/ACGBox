package org.killze.acgbox.service.impl;

import org.killze.acgbox.config.MeilisearchConfig.MeilisearchConnection;
import org.killze.acgbox.search.Document;
import org.killze.acgbox.vo.content.SearchRebuildVO;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/** 消费已提交的作品变更。待办只保存编号，不保存可能过期的作品内容。 */
@Component
class SearchIncrementalSync {
    private final MeilisearchConnection connection;
    private final SearchDocuments documents;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final TransactionTemplate lock;
    private final TransactionTemplate snapshot;
    private final AtomicBoolean busy = new AtomicBoolean();

    SearchIncrementalSync(ObjectProvider<MeilisearchConnection> provider, SearchDocuments documents,
                          JdbcTemplate jdbc, ObjectMapper json, PlatformTransactionManager manager) {
        this.connection = provider.getIfAvailable();
        this.documents = documents;
        this.jdbc = jdbc;
        this.json = json;
        lock = new TransactionTemplate(manager);
        snapshot = new TransactionTemplate(manager);
        snapshot.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        snapshot.setReadOnly(true);
    }

    /** 复用现有定时调度，网络等待不占用导入清理的调度线程。 */
    @Scheduled(fixedDelay = 5000, initialDelay = 5000)
    void synchronize() {
        if (connection == null || !busy.compareAndSet(false, true)) {
            return;
        }
        Thread.startVirtualThread(() -> {
            String id = UUID.randomUUID().toString();
            try {
                lock.executeWithoutResult(tx -> consume(id));
            } catch (RuntimeException e) {
                // 数据库不可用或确认事务回滚时保留待办，下一轮重新读取。
                SearchRebuildFailure.report(id, "增量同步数据库操作", null, e);
            } finally {
                busy.set(false);
            }
        });
    }

    private void consume(String id) {
        String target = connection.index();
        // 允许先发布代码、后执行独立脚本；未完成基准重建的目标不自动建索引。
        if (!Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT to_regclass('public.search_sync_queue') IS NOT NULL", Boolean.class))
                || !SearchIndexServiceImpl.tryLock(jdbc, target)) {
            return;
        }
        var rows = jdbc.query("""
                SELECT s.progress FROM search_sync_target t JOIN search_rebuild_state s USING (target)
                WHERE t.target = ? AND t.ready
                """, (rs, n) -> json.readValue(rs.getString(1), SearchRebuildVO.class), target);
        if (rows.isEmpty() || SearchIndexServiceImpl.blocksSync(rows.getFirst())) {
            return;
        }
        var pending = jdbc.query("""
                SELECT work_type, work_id, revision FROM search_sync_queue
                WHERE target = ? AND retry_at <= now() ORDER BY retry_at, work_type, work_id LIMIT 100
                """, (rs, n) -> new Pending(rs.getString(1), rs.getLong(2), rs.getLong(3)), target);
        if (pending.isEmpty()) {
            return;
        }

        // 快照结束后再访问搜索服务；此时只保留目标咨询锁，不锁业务行或待办行。
        var client = new SearchIndexClient(connection, id);
        client.begin("读取增量作品及关联");
        boolean success = false;
        try {
            var current = snapshot.execute(tx -> read(pending));
            var removed = new LinkedHashSet<String>();
            pending.forEach(item -> removed.add(item.type() + "_" + item.id()));
            current.forEach(doc -> removed.remove(doc.id()));
            client.synchronize(current, List.copyOf(removed));
            success = true;
        } catch (RuntimeException e) {
            client.report(e);
        }

        // 新提交会推进 revision；旧批次无权确认或推迟新版。失败最多退避五分钟。
        String action = success ? "DELETE FROM search_sync_queue" : """
                UPDATE search_sync_queue SET attempts = attempts + 1,
                    retry_at = clock_timestamp() + LEAST(300, 5 * (1 << LEAST(attempts, 6))) * interval '1 second'
                """;
        jdbc.batchUpdate(action + " WHERE target = ? AND work_type = ? AND work_id = ? AND revision = ?",
                pending.stream().map(item -> new Object[]{target, item.type(), item.id(), item.revision()}).toList());
    }

    /** 每类最多查询一批，未查到的作品已删除或不再公开。 */
    private List<Document> read(List<Pending> pending) {
        List<Document> result = new ArrayList<>();
        for (String type : List.of("anime", "book")) {
            var ids = pending.stream().filter(item -> type.equals(item.type())).map(Pending::id).toList();
            result.addAll(documents.changed("anime".equals(type), ids));
        }
        return result;
    }

    private record Pending(String type, long id, long revision) {}
}
