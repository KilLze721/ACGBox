package org.killze.acgbox.service.impl;

import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.vo.content.SearchRebuildVO;
import org.killze.acgbox.search.Document;
import org.killze.acgbox.config.MeilisearchConfig.MeilisearchConnection;
import org.killze.acgbox.service.SearchIndexService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** 同一业务库内按索引互斥。任务进度独立提交，其他实例也能查询。 */
@Service
public class SearchIndexServiceImpl implements SearchIndexService {
    private static final SearchRebuildVO IDLE = new SearchRebuildVO(null, "IDLE", "尚未重建", 0, 0, 0, 0, null);
    private static final String SWITCHING = "正在交换索引";
    private static final String UNKNOWN = "交换结果待核实";
    private final MeilisearchConnection connection;
    private final SearchDocuments documents;
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final TransactionTemplate lock;
    private final TransactionTemplate outside;
    private final TransactionTemplate barrier;
    private volatile SearchRebuildVO running;

    public SearchIndexServiceImpl(ObjectProvider<MeilisearchConnection> provider, SearchDocuments documents,
                                  JdbcTemplate jdbc, ObjectMapper json, PlatformTransactionManager manager) {
        this.connection = provider.getIfAvailable();
        this.documents = documents;
        this.jdbc = jdbc;
        this.json = json;
        this.lock = new TransactionTemplate(manager);
        this.outside = new TransactionTemplate(manager);
        outside.setPropagationBehavior(TransactionDefinition.PROPAGATION_NOT_SUPPORTED);
        this.barrier = new TransactionTemplate(manager);
    }

    @Override
    public SearchRebuildVO status() {
        if (connection == null) {
            return IDLE;
        }
        try {
            var rows = jdbc.query("SELECT progress FROM search_rebuild_state WHERE target = ?",
                    (rs, n) -> json.readValue(rs.getString(1), SearchRebuildVO.class), connection.index());
            return rows.isEmpty() ? IDLE : rows.getFirst();
        } catch (DataAccessException e) {
            throw new BusinessException("无法读取重建进度，请检查数据库和搜索重建脚本");
        }
    }

    private void save(SearchRebuildVO progress) {
        jdbc.update("""
                INSERT INTO search_rebuild_state(target, progress) VALUES (?, ?)
                ON CONFLICT(target) DO UPDATE SET progress = EXCLUDED.progress
                """, connection.index(), json.writeValueAsString(progress));
    }

    /** 请求只等待数据库抢锁与任务登记，搜索服务的请求全部在后台执行。 */
    @Override
    public synchronized SearchRebuildVO rebuild() {
        if (connection == null) {
            throw new BusinessException("未配置 Meilisearch 业务密钥，无法重建搜索索引");
        }
        var active = running;
        if (active != null) {
            return active;
        }
        var started = new CompletableFuture<SearchRebuildVO>();
        Thread.startVirtualThread(() -> {
            try {
                lock.executeWithoutResult(tx -> {
                    boolean acquired = Boolean.TRUE.equals(jdbc.queryForObject(
                            "SELECT pg_try_advisory_xact_lock(hashtextextended(?, 0))", Boolean.class,
                            "search-rebuild:" + connection.index()));
                    // 仅保留事务级互斥锁，批次读取、进度和最终短锁不加入外层事务。
                    outside.executeWithoutResult(ignored -> start(acquired, started));
                });
            } catch (RuntimeException e) {
                var activeJob = running;
                SearchRebuildFailure.report(activeJob == null ? null : activeJob.taskId(),
                        activeJob == null ? "登记重建任务" : "结束重建任务", null, e);
                started.completeExceptionally(e);
            } finally {
                running = null;
            }
        });
        try {
            return started.orTimeout(5, TimeUnit.SECONDS).join();
        } catch (RuntimeException e) {
            throw new BusinessException("重建启动失败，请检查数据库和搜索重建脚本后查询任务状态");
        }
    }

    private void start(boolean acquired, CompletableFuture<SearchRebuildVO> started) {
        var last = status();
        if (!acquired) {
            // 其他实例可能刚刚取得锁，还没有提交首次进度。
            for (int i = 0; i < 20 && !"RUNNING".equals(last.status()); i++) {
                pause();
                last = status();
            }
            started.complete(last);
            return;
        }
        if (UNKNOWN.equals(last.stage()) || SWITCHING.equals(last.stage())) {
            // 进程中断或交换应答丢失时，仅核对旧任务，不允许重复交换。
            var previous = new SearchIndexClient(connection, last.taskId());
            try {
                if (!previous.confirmSwap()) {
                    started.complete(uncertain(last, last.errorMessage()));
                    return;
                }
            } catch (SearchIndexClient.Rejected e) {
                // 原任务已明确失败，可以安全清理并重新发起。
                previous.report(e);
            } catch (RuntimeException e) {
                String reason = previous.report(e);
                started.complete(uncertain(last, last.errorMessage() == null ? reason : last.errorMessage()));
                return;
            }
            previous.cleanup(true);
        } else if ("RUNNING".equals(last.status())) {
            new SearchIndexClient(connection, last.taskId()).cleanup(true);
        }
        if (started.isDone()) {
            return;
        }
        var job = new Job();
        job.progress("准备临时索引");
        started.complete(job.state);
        job.run();
    }

    private SearchRebuildVO uncertain(SearchRebuildVO last, String reason) {
        String hint = "请核对搜索服务交换任务，确认前保留两个索引";
        String message = reason == null ? hint : reason.endsWith(hint) ? reason : reason + "；" + hint;
        var result = new SearchRebuildVO(last.taskId(), "FAILED", UNKNOWN, last.total(), last.processed(),
                last.animeCount(), last.bookCount(), message);
        save(result);
        return result;
    }

    private static void pause() {
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("重建中断");
        }
    }

    /** 每个任务独立保存已确认的文档摘要，不在内存中保留所有作品正文。 */
    private final class Job {
        final String id = UUID.randomUUID().toString();
        final SearchIndexClient client = new SearchIndexClient(connection, id);
        final Map<String, byte[]> hashes = new HashMap<>();
        SearchRebuildVO state;
        long total;
        long animeCount;
        long bookCount;
        boolean switching;

        void run() {
            boolean success = false;
            String error = null;
            try {
                client.begin("统计公开作品");
                total = barrier.execute(tx -> documents.total());
                progress("初始化搜索设置");
                client.prepare();
                for (int round = 0; round < 10; round++) {
                    long revision = barrier.execute(tx -> revision());
                    scan(round == 0 ? "写入公开作品" : "补齐作品变化");
                    total = hashes.size();
                    progress("核对公开作品");
                    boolean ready = barrier.execute(tx -> {
                        if (revision != revision()) {
                            return false;
                        }
                        // 独立提交切换标记，进程中断后可根据任务编号核实，不能再次交换。
                        outside.executeWithoutResult(ignored -> progress(SWITCHING));
                        switching = true;
                        return client.swap() || client.confirmSwap();
                    });
                    if (!switching) {
                        continue;
                    }
                    success = ready || (confirm() && barrier.execute(tx -> revision == revision()));
                    break;
                }
                if (!switching) {
                    error = "作品持续变动，请稍后重新发起";
                }
            } catch (SearchIndexClient.Rejected e) {
                switching = false;
                error = client.report(e);
            } catch (RuntimeException | NoSuchAlgorithmException e) {
                error = client.report(e);
            }
            if (switching && !success) {
                String reason = client.swapError();
                if (reason == null) {
                    reason = error == null ? client.report(new SearchRebuildFailure("交换结果尚未确认")) : error;
                }
                uncertain(state, reason);
                return;
            }
            String cleanupError = client.cleanup(false);
            String stage = success ? "重建完成" : "重建失败";
            if (cleanupError != null) {
                stage += "，" + cleanupError + "（待清理）";
            }
            save(new SearchRebuildVO(id, success ? "SUCCEEDED" : "FAILED",
                    stage,
                    state.total(), state.processed(), animeCount, bookCount, error));
        }

        /** 在扫描起止处排除未提交的写事务，第二次锁只覆盖版本检查和一次交换。 */
        long revision() {
            client.begin("锁定作品表并检查版本");
            jdbc.execute("SET LOCAL lock_timeout = '1500ms'");
            jdbc.execute("""
                    LOCK TABLE anime, book, broadcast_type, book_type, work_visibility, alias, series, series_item,
                    person, person_relation, company, company_relation, tag, tag_relation IN SHARE MODE
                    """);
            return jdbc.queryForObject("SELECT CASE WHEN is_called THEN last_value ELSE 0 END FROM search_catalog_revision", Long.class);
        }

        boolean confirm() {
            for (int attempt = 0; attempt < 10; attempt++) {
                pause();
                try {
                    if (client.confirmSwap()) {
                        return true;
                    }
                } catch (org.springframework.web.client.RestClientException e) {
                    // 只重试查询，不重发交换。
                    if (attempt == 9) {
                        throw e;
                    }
                }
            }
            return false;
        }

        /** 每轮从头复核；只补写变化的文档，并删除本轮已不再公开的编号。 */
        void scan(String stage) throws NoSuchAlgorithmException {
            progress(stage);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            var missing = new HashSet<>(hashes.keySet());
            for (boolean anime : List.of(true, false)) {
                long after = Long.MIN_VALUE;
                while (true) {
                    // 每批独立会话，复核时不能命中上轮 MyBatis 一级缓存；发请求前释放连接。
                    long cursor = after;
                    client.begin(anime ? "读取动画及关联资料" : "读取书籍及关联资料");
                    var batch = barrier.execute(tx -> documents.batch(anime, cursor));
                    if (batch.isEmpty()) {
                        break;
                    }
                    after = batch.getLast().workId();
                    client.begin("计算文档摘要");
                    var changes = new ArrayList<Document>();
                    var pending = new HashMap<String, byte[]>();
                    for (var doc : batch) {
                        missing.remove(doc.id());
                        byte[] hash = digest.digest(json.writeValueAsBytes(doc));
                        if (!Arrays.equals(hash, hashes.get(doc.id()))) {
                            changes.add(doc);
                            pending.put(doc.id(), hash);
                        }
                    }
                    if (!changes.isEmpty()) {
                        client.write(changes);
                        pending.forEach((key, hash) -> {
                            if (hashes.put(key, hash) == null) {
                                adjust(key, 1);
                            }
                        });
                        progress(stage);
                    }
                }
            }
            var removed = List.copyOf(missing);
            for (int i = 0; i < removed.size(); i += 100) {
                var ids = removed.subList(i, Math.min(i + 100, removed.size()));
                client.remove(ids);
                ids.forEach(key -> {
                    hashes.remove(key);
                    adjust(key, -1);
                });
                progress(stage);
            }
        }

        private void adjust(String key, int change) {
            if (key.startsWith("anime_")) {
                animeCount += change;
            } else {
                bookCount += change;
            }
        }

        void progress(String stage) {
            client.begin("保存重建进度");
            state = new SearchRebuildVO(id, "RUNNING", stage, Math.max(total, hashes.size()), hashes.size(),
                    animeCount, bookCount, null);
            save(state);
            running = state;
        }
    }
}
