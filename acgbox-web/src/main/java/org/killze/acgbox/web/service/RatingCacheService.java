package org.killze.acgbox.web.service;

import org.killze.acgbox.web.mapper.UserCollectionMapper;
import org.killze.acgbox.web.mapper.UserCollectionMapper.RatingSummaryRow;
import org.killze.acgbox.web.mapper.UserCollectionMapper.TargetRatingRow;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 社区评分 Redis 缓存。
 *
 * PostgreSQL 的 user_collection 是事实源；缓存只保存按作品类型和 ID 隔离的聚合值。
 * 冷页一次分组 SQL 回填，批次读优先 MGET；Redis 故障时回退 PostgreSQL。
 * 写入使用版本 CAS，避免旧查询覆盖评分变更后的新缓存。
 */
@Service
public class RatingCacheService {

    private static final Logger log = LoggerFactory.getLogger(RatingCacheService.class);

    /** 聚合缓存 5 分钟；版本键多活 5 分钟，避免版本先于缓存过期。 */
    private static final int CACHE_TTL_SECONDS = 300;
    private static final int VERSION_TTL_SECONDS = 600;
    private static final int MAX_INVALIDATE_ATTEMPTS = 2;

    private static final DefaultRedisScript<String> VERSION_SCRIPT = new DefaultRedisScript<>();
    private static final DefaultRedisScript<Long> CACHE_CAS_SCRIPT = new DefaultRedisScript<>();
    private static final DefaultRedisScript<Long> INVALIDATE_SCRIPT = new DefaultRedisScript<>();

    static {
        VERSION_SCRIPT.setLocation(new ClassPathResource("redis/catalog/rating-version.lua"));
        VERSION_SCRIPT.setResultType(String.class);
        CACHE_CAS_SCRIPT.setLocation(new ClassPathResource("redis/catalog/rating-cache-cas.lua"));
        CACHE_CAS_SCRIPT.setResultType(Long.class);
        INVALIDATE_SCRIPT.setLocation(new ClassPathResource("redis/catalog/rating-invalidate.lua"));
        INVALIDATE_SCRIPT.setResultType(Long.class);
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final UserCollectionMapper collectionMapper;
    private final StringRedisTemplate redis;

    public RatingCacheService(UserCollectionMapper collectionMapper, StringRedisTemplate redis) {
        this.collectionMapper = collectionMapper;
        this.redis = redis;
    }

    /** 一次读取当前页全部作品的聚合值；命中走 MGET，缺失 ID 只查一次分组 SQL。 */
    public Map<Long, RatingSummaryRow> summaries(String targetType, List<Long> targetIds) {
        List<Long> ids = targetIds.stream().filter(Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, RatingSummaryRow> result = new HashMap<>();
        List<Long> missing = new ArrayList<>();
        Map<Long, String> versions = new HashMap<>();
        List<String> cacheKeys = ids.stream().map(id -> cacheKey(targetType, id)).toList();
        List<String> versionKeys = ids.stream().map(id -> versionKey(targetType, id)).toList();
        List<String> keys = new ArrayList<>(cacheKeys);
        keys.addAll(versionKeys);
        List<String> values;
        try {
            values = redis.opsForValue().multiGet(keys);
        } catch (DataAccessException exception) {
            log.warn("社区评分缓存批量读取失败，回退 PostgreSQL: type={}, count={}", targetType, ids.size());
            return loadFromDatabase(targetType, ids);
        }
        for (int i = 0; i < ids.size(); i++) {
            String value = values != null && i < values.size() ? values.get(i) : null;
            int versionIndex = ids.size() + i;
            String version = values != null && versionIndex < values.size() ? values.get(versionIndex) : null;
            CachedRating cached = parse(value);
            if (cached == null || version == null || !version.equals(cached.version())) {
                missing.add(ids.get(i));
                versions.put(ids.get(i), version);
            } else {
                result.put(ids.get(i), cached.toRow());
            }
        }
        if (!missing.isEmpty()) {
            try {
                // 查询前固定版本；版本键缺失时先初始化，避免把旧查询结果写到新版本上。
                for (Long id : missing) {
                    if (versions.get(id) == null) {
                        versions.put(id, version(targetType, id));
                    }
                }
            } catch (DataAccessException exception) {
                log.warn("社区评分缓存版本读取失败，回退 PostgreSQL: type={}, count={}", targetType, missing.size());
                return loadFromDatabase(targetType, ids);
            }
            Map<Long, RatingSummaryRow> loaded = loadFromDatabase(targetType, missing);
            for (Long id : missing) {
                RatingSummaryRow row = loaded.getOrDefault(id, zero());
                result.put(id, row);
                cache(targetType, id, row, versions.get(id));
            }
        }
        return result;
    }

    /** 详情使用的单条聚合，与目录列表共用同一缓存键和值。 */
    public RatingSummaryRow summary(String targetType, long targetId) {
        String value;
        String version;
        try {
            value = redis.opsForValue().get(cacheKey(targetType, targetId));
            version = redis.opsForValue().get(versionKey(targetType, targetId));
        } catch (DataAccessException exception) {
            log.warn("社区评分缓存读取失败，回退 PostgreSQL: type={}, targetId={}", targetType, targetId);
            value = null;
            version = null;
        }
        CachedRating cached = parse(value);
        if (cached != null && version != null && version.equals(cached.version())) {
            return cached.toRow();
        }
        if (version == null) {
            try {
                version = version(targetType, targetId);
            } catch (DataAccessException exception) {
                version = null;
            }
        }
        RatingSummaryRow row = collectionMapper.selectRatingSummary(targetType, targetId);
        RatingSummaryRow normalized = row == null || row.ratingCount() == 0 ? zero() : row;
        if (version != null) {
            cache(targetType, targetId, normalized, version);
        }
        return normalized;
    }

    /**
     * 评分实际变化后删除缓存并递增版本。
     * 失败只做有界重试和告警，缓存 TTL 作为最终兜底，不影响已提交的收藏或评分。
     */
    public void invalidate(String targetType, long targetId) {
        for (int attempt = 1; attempt <= MAX_INVALIDATE_ATTEMPTS; attempt++) {
            try {
                redis.execute(INVALIDATE_SCRIPT, List.of(cacheKey(targetType, targetId),
                        versionKey(targetType, targetId)), Integer.toString(VERSION_TTL_SECONDS));
                return;
            } catch (DataAccessException exception) {
                if (attempt == MAX_INVALIDATE_ATTEMPTS) {
                    log.warn("社区评分缓存失效失败，等待 TTL 兜底: type={}, targetId={}",
                            targetType, targetId);
                } else {
                    sleepQuietly();
                }
            }
        }
    }

    /** 一次分组 SQL 读取缺失作品；零评分作品也生成并缓存空聚合。 */
    private Map<Long, RatingSummaryRow> loadFromDatabase(String targetType, List<Long> ids) {
        Map<Long, RatingSummaryRow> loaded = new HashMap<>();
        if (ids.isEmpty()) {
            return loaded;
        }
        for (TargetRatingRow row : collectionMapper.selectRatingSummaries(targetType, ids)) {
            loaded.put(row.targetId(), new RatingSummaryRow(row.ratingCount(), normalize(row.averageRating()),
                    row.score1(), row.score2(), row.score3(), row.score4(), row.score5(),
                    row.score6(), row.score7(), row.score8(), row.score9(), row.score10()));
        }
        for (Long id : ids) {
            loaded.putIfAbsent(id, zero());
        }
        return loaded;
    }

    /** 在查询 PostgreSQL 前固定缓存版本；版本键丢失时初始化，CAS 仍会阻止并发失效后的旧值。 */
    private String version(String targetType, long targetId) {
        return redis.execute(VERSION_SCRIPT, List.of(versionKey(targetType, targetId)),
                Integer.toString(VERSION_TTL_SECONDS));
    }

    /** 以查询前读到的版本执行 CAS 写入，版本变化时放弃旧查询结果。 */
    private void cache(String targetType, long targetId, RatingSummaryRow row, String expectedVersion) {
        if (expectedVersion == null) {
            return;
        }
        try {
            String payload = JSON.writeValueAsString(new CachedRating(normalize(row.averageRating()),
                    row.ratingCount(), distribution(row), expectedVersion));
            redis.execute(CACHE_CAS_SCRIPT, List.of(versionKey(targetType, targetId),
                            cacheKey(targetType, targetId)), expectedVersion, payload,
                    Integer.toString(CACHE_TTL_SECONDS));
        } catch (RuntimeException exception) {
            log.warn("社区评分缓存回填失败，保留 PostgreSQL 结果: type={}, targetId={}",
                    targetType, targetId);
        }
    }

    private CachedRating parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            CachedRating cached = JSON.readValue(value, CachedRating.class);
            return cached.distribution() != null && cached.distribution().size() == 10
                    && cached.distribution().stream().noneMatch(Objects::isNull) ? cached : null;
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private List<Long> distribution(RatingSummaryRow row) {
        return List.of(row.score1(), row.score2(), row.score3(), row.score4(), row.score5(),
                row.score6(), row.score7(), row.score8(), row.score9(), row.score10());
    }

    private BigDecimal normalize(BigDecimal average) {
        return average == null ? null : average.setScale(1, RoundingMode.HALF_UP);
    }

    private RatingSummaryRow zero() {
        return new RatingSummaryRow(0, null, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    private String cacheKey(String targetType, long targetId) {
        return "acgbox:web-rating:cache:" + targetType + ":" + targetId;
    }

    private String versionKey(String targetType, long targetId) {
        return "acgbox:web-rating:version:" + targetType + ":" + targetId;
    }

    private void sleepQuietly() {
        try {
            Thread.sleep(25L);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    /** 缓存 JSON 结构；average 为 null 表示零评分，version 用于校验缓存是否仍属于当前版本。 */
    private record CachedRating(BigDecimal average, long ratingCount, List<Long> distribution, String version) {
        private RatingSummaryRow toRow() {
            return new RatingSummaryRow(ratingCount, average,
                    distribution.get(0), distribution.get(1), distribution.get(2), distribution.get(3),
                    distribution.get(4), distribution.get(5), distribution.get(6), distribution.get(7),
                    distribution.get(8), distribution.get(9));
        }
    }
}
