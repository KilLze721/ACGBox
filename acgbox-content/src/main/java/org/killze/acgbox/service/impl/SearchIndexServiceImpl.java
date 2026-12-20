package org.killze.acgbox.service.impl;

import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.vo.content.SearchRebuildVO;
import org.killze.acgbox.vo.content.SearchIndexStatsVO;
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
    private static final SearchRebuildVO IDLE = new SearchRebuildVO(null, "IDLE", "尚未重建", 0, 0, 0, 0, null, null);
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
    private CompletableFuture<SearchRebuildVO> starting;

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

    /** 只统计正式索引，未配置搜索服务时仍提供公开作品总数。 */
    @Override
    public SearchIndexStatsVO stats() {
        Long indexedCount = connection == null ? null : SearchIndexClient.documentCount(connection);
        return new SearchIndexStatsVO(indexedCount, documents.total());
    }

    @Override
    public SearchRebuildVO status() {
        if (connection == null) {
            return IDLE;
        }
        try {
            var last = storedStatus();
            if (!"RUNNING".equals(last.status())) {
                return last;
            }
            // 只读检查单个 bigint 咨询锁的高低位，不参与抢锁，避免轮询挡住真正的重建请求。
            boolean active = Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM pg_locks
                        WHERE locktype = 'advisory' AND granted AND objsubid = 1
                          AND database = (SELECT oid FROM pg_database WHERE datname = current_database())
                          AND ((classid::bigint << 32) | objid::bigint) = hashtextextended(?, 0))
                    """, Boolean.class, "search-rebuild:" + connection.index()));
            if (active) {
                return last;
            }
            var current = storedStatus();
            if (!last.equals(current)) {
                return current;
            }
            // 交换前中断没有动过正式索引，页面可重新发起，GET 不改写库内进度。
            if (!blocksSync(last)) {
                return new SearchRebuildVO(last.taskId(), "FAILED", "重建已中断", last.total(), last.processed(),
                        last.animeCount(), last.bookCount(), "原重建进程已退出，请重新发起重建", last.swapTaskUid());
            }
            return new SearchRebuildVO(last.taskId(), "FAILED", UNKNOWN, last.total(), last.processed(),
                    last.animeCount(), last.bookCount(), "交换进程已中断，请再次点击重建核实原任务", last.swapTaskUid());
        } catch (DataAccessException e) {
            throw new BusinessException("无法读取重建进度，请检查数据库和搜索重建脚本");
        }
    }

    /** 发起方在持锁后只读取持久化状态，不使用页面的中断提示。 */
    private SearchRebuildVO storedStatus() {
        var rows = jdbc.query("SELECT progress FROM search_rebuild_state WHERE target = ?",
                (rs, n) -> json.readValue(rs.getString(1), SearchRebuildVO.class), connection.index());
        return rows.isEmpty() ? IDLE : rows.getFirst();
    }

    private void save(SearchRebuildVO progress) {
        jdbc.update("""
                INSERT INTO search_rebuild_state(target, progress) VALUES (?, ?)
                ON CONFLICT(target) DO UPDATE SET progress = EXCLUDED.progress
                """, connection.index(), json.writeValueAsString(progress));
    }

    /** 请求只等待数据库抢锁与任务登记，搜索服务的请求全部在后台执行。 */
    @Override
    public SearchRebuildVO rebuild() {
        if (connection == null) {
            throw new BusinessException("未配置 Meilisearch 业务密钥，无法重建搜索索引");
        }
        var active = running;
        if (active != null) {
            return active;
        }
        try {
            return startOnce().orTimeout(5, TimeUnit.SECONDS).join();
        } catch (RuntimeException e) {
            if (e.getCause() instanceof BusinessException failure) {
                throw failure;
            }
            throw new BusinessException("重建启动失败，请检查数据库和搜索重建脚本后查询任务状态");
        }
    }

    /** 并发点击共享同一次登记或恢复结果，不能在等待原任务恢复后再启动一次重建。 */
    private synchronized CompletableFuture<SearchRebuildVO> startOnce() {
        if (starting != null) {
            return starting;
        }
        var started = new CompletableFuture<SearchRebuildVO>();
        starting = started;
        Thread.startVirtualThread(() -> {
            try {
                lock.executeWithoutResult(tx -> {
                    boolean acquired = tryLock(jdbc, connection.index());
                    // 增量也持有同一把锁。短暂等待当前批次，不能把上一次成功误报成本次启动结果。
                    for (int i = 0; !acquired && i < 30; i++) {
                        var current = storedStatus();
                        if ("RUNNING".equals(current.status())) {
                            started.complete(current);
                            return;
                        }
                        pause();
                        acquired = tryLock(jdbc, connection.index());
                    }
                    if (!acquired) {
                        started.completeExceptionally(new BusinessException("索引同步中，请稍后重试"));
                        return;
                    }
                    // 仅保留事务级互斥锁，批次读取、进度和最终短锁不加入外层事务。
                    outside.executeWithoutResult(ignored -> start(started));
                });
            } catch (RuntimeException e) {
                var activeJob = running;
                SearchRebuildFailure.report(activeJob == null ? null : activeJob.taskId(),
                        activeJob == null ? "登记重建任务" : "结束重建任务", null, e);
                started.completeExceptionally(e);
            } finally {
                synchronized (SearchIndexServiceImpl.this) {
                    running = null;
                    starting = null;
                }
            }
        });
        return started;
    }

    /** 同一库中的所有实例按目标互斥，锁随事务结束释放。 */
    static boolean tryLock(JdbcTemplate jdbc, String target) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT pg_try_advisory_xact_lock(hashtextextended(?, 0))", Boolean.class, "search-rebuild:" + target));
    }

    /** 消费者已经取得同一把锁，遗留的交换前进度不影响旧基准；交换未核实时必须暂停。 */
    static boolean blocksSync(SearchRebuildVO state) {
        return UNKNOWN.equals(state.stage()) || SWITCHING.equals(state.stage());
    }

    private void start(CompletableFuture<SearchRebuildVO> started) {
        var last = storedStatus();
        if (blocksSync(last)) {
            // 进程中断或交换应答丢失时，仅核对旧任务，不允许重复交换。
            var previous = new SearchIndexClient(connection, last.taskId(), last.swapTaskUid());
            boolean confirmed = false;
            try {
                confirmed = previous.confirmSwap();
                if (!confirmed) {
                    started.complete(uncertain(last, last.errorMessage(), previous.swapTaskUid()));
                    return;
                }
            } catch (SearchIndexClient.Rejected e) {
                // 原任务已明确失败，可以安全清理并重新发起。
                previous.report(e);
            } catch (RuntimeException e) {
                String reason = previous.report(e);
                started.complete(uncertain(last, reason, previous.swapTaskUid()));
                return;
            }
            String cleanupError = previous.cleanup(true);
            if (confirmed) {
                // 恢复成功就是本次请求的结果，不能再创建临时索引或执行第二次交换。
                String stage = cleanupError == null ? "重建完成" : "重建完成，" + cleanupError + "（待清理）";
                var recovered = new SearchRebuildVO(last.taskId(), "SUCCEEDED", stage, last.total(), last.processed(),
                        last.animeCount(), last.bookCount(), null, previous.swapTaskUid());
                save(recovered);
                started.complete(recovered);
                return;
            }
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

    private SearchRebuildVO uncertain(SearchRebuildVO last, String reason, Long swapTaskUid) {
        String hint = "请核对搜索服务交换任务，确认前保留两个索引";
        String message = reason == null ? hint : reason.endsWith(hint) ? reason : reason + "；" + hint;
        var result = new SearchRebuildVO(last.taskId(), "FAILED", UNKNOWN, last.total(), last.processed(),
                last.animeCount(), last.bookCount(), message, swapTaskUid);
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
                        return client.swap(() -> outside.executeWithoutResult(ignored -> progress(SWITCHING)))
                                || client.confirmSwap();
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
                uncertain(state, reason, client.swapTaskUid());
                return;
            }
            String cleanupError = client.cleanup(false);
            String stage = success ? "重建完成" : "重建失败";
            if (cleanupError != null) {
                stage += "，" + cleanupError + "（待清理）";
            }
            save(new SearchRebuildVO(id, success ? "SUCCEEDED" : "FAILED",
                    stage,
                    state.total(), state.processed(), animeCount, bookCount, error, client.swapTaskUid()));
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
            // 全局历史已查完仍无匹配时，留待下次人工核实，不连续全量翻页。
            if (client.swapTaskUid() == null) {
                return false;
            }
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
                    animeCount, bookCount, null, client.swapTaskUid());
            save(state);
            running = state;
        }
    }
}
