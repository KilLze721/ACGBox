package org.killze.acgbox.web;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.vo.web.WebCollectionVO;
import org.killze.acgbox.vo.web.WebRatingSummaryVO;
import org.killze.acgbox.web.mapper.PublicCatalogMapper;
import org.killze.acgbox.web.mapper.UserCollectionMapper;
import org.killze.acgbox.web.service.CatalogTarget;
import org.killze.acgbox.web.service.CollectionService;
import org.killze.acgbox.web.service.impl.CollectionServiceImpl;
import org.killze.acgbox.web.service.RatingCacheService;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 收藏、评分和社区聚合的真实 PostgreSQL 集成测试。
 *
 * 只在显式提供隔离测试库端口时运行；使用独立的 acgbox_collection_test 数据库和
 * 脚本 sql/20261206_create_user_collection.sql，不读取生产配置或业务库。
 */
@EnabledIfEnvironmentVariable(named = "ACGBOX_TEST_COLLECTION_PG_PORT", matches = "[0-9]+")
class CollectionServiceIntegrationTests {

    private static final CatalogTarget ANIME_7 = CatalogTarget.of("ANIME", 7);
    private static final CatalogTarget BOOK_7 = CatalogTarget.of("BOOK", 7);
    private static final CatalogTarget ANIME_8 = CatalogTarget.of("ANIME", 8);
    private static final CatalogTarget ANIME_999 = CatalogTarget.of("ANIME", 999);

    private JdbcTemplate db;
    private CollectionService service;

    @BeforeEach
    void setUp() throws Exception {
        var dataSource = new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:"
                + Integer.parseInt(System.getenv("ACGBOX_TEST_COLLECTION_PG_PORT")) + "/acgbox_collection_test",
                "acgbox_test", "acgbox_collection_test");
        db = new JdbcTemplate(dataSource);
        db.execute("""
                CREATE TABLE IF NOT EXISTS user_account (
                    id bigint PRIMARY KEY, username varchar(50) NOT NULL, email varchar(254),
                    email_verified_at timestamp, role varchar(20) NOT NULL,
                    enabled boolean NOT NULL DEFAULT true, token_version bigint NOT NULL DEFAULT 0
                )
                """);
        db.execute("CREATE TABLE IF NOT EXISTS anime (id bigint PRIMARY KEY, name varchar(255) NOT NULL)");
        db.execute("CREATE TABLE IF NOT EXISTS book (id bigint PRIMARY KEY, name varchar(255) NOT NULL)");
        db.execute("""
                CREATE TABLE IF NOT EXISTS work_visibility (
                    target_type varchar(16) NOT NULL, target_id bigint NOT NULL,
                    is_public boolean NOT NULL DEFAULT true,
                    PRIMARY KEY (target_type, target_id)
                )
                """);
        new ResourceDatabasePopulator(new FileSystemResource("../sql/20261206_create_user_collection.sql"))
                .execute(dataSource);
        db.execute("TRUNCATE user_collection, work_visibility, anime, book, user_account");
        db.update("""
                INSERT INTO user_account (id, username, role) VALUES
                    (1, 'box_0001', 'USER'), (2, 'box_0002', 'USER'), (3, 'box_0003', 'ADMIN')
                """);
        db.update("INSERT INTO anime (id, name) VALUES (7, '动画七'), (8, '隐藏动画')");
        db.update("INSERT INTO book (id, name) VALUES (7, '书籍七')");
        db.update("""
                INSERT INTO work_visibility (target_type, target_id, is_public)
                VALUES ('ANIME', 8, false)
                """);

        Configuration configuration = new Configuration(new Environment(
                "collection", new SpringManagedTransactionFactory(), dataSource));
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(UserCollectionMapper.class);
        // 手动构建会话时也要加载目录复用的内容查询片段。
        for (String resource : List.of("mapper/CatalogSourceMapper.xml", "mapper/PublicCatalogMapper.xml")) {
            try (var xml = Resources.getResourceAsStream(resource)) {
                new XMLMapperBuilder(xml, configuration, resource, configuration.getSqlFragments()).parse();
            }
        }
        var session = new SqlSessionTemplate(new SqlSessionFactoryBuilder().build(configuration));
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenReturn(mock(org.springframework.data.redis.core.ValueOperations.class));
        service = new CollectionServiceImpl(session.getMapper(PublicCatalogMapper.class),
                session.getMapper(UserCollectionMapper.class), new RatingCacheService(
                        session.getMapper(UserCollectionMapper.class), redis));
    }

    @Test
    void statusAndRatingFollowTheAgreedContract() {
        assertEquals(new WebCollectionVO(null, null), service.get(1L, ANIME_7));

        assertEquals(new WebCollectionVO("WANT", null), service.saveStatus(1L, ANIME_7, "WANT"));
        assertEquals(new WebCollectionVO("DOING", null), service.saveStatus(1L, ANIME_7, "DOING"));
        assertEquals(1, count(), "重复设置状态只能保留一条收藏");

        assertEquals(new WebCollectionVO("DOING", 8), service.saveRating(1L, ANIME_7, 8));
        assertEquals(new WebCollectionVO("DONE", 8), service.saveStatus(1L, ANIME_7, "DONE"),
                "切换状态必须保留评分");

        assertEquals(new WebCollectionVO("DONE", null), service.saveRating(1L, ANIME_7, null));
        assertEquals(1, count(), "清除评分必须保留收藏");

        assertEquals(new WebCollectionVO("DONE", 9), service.saveRating(1L, ANIME_7, 9));
        assertEquals(new WebCollectionVO(null, null), service.saveStatus(1L, ANIME_7, null));
        assertEquals(0, count(), "取消收藏必须连同评分一起删除");

        assertEquals("请先收藏作品后再评分",
                assertThrows(BusinessException.class, () -> service.saveRating(1L, ANIME_7, 8)).getMessage());
        assertEquals(0, count(), "评分失败不能复活已删除的收藏");
    }

    @Test
    void ratingSummaryUsesOnlyEffectiveUserRatings() {
        rate(1L, 8);
        rate(2L, 9);
        rate(3L, 8);

        WebRatingSummaryVO summary = service.ratingSummary(ANIME_7);
        assertEquals(new BigDecimal("8.3"), summary.average());
        assertEquals(3, summary.count());
        assertEquals(List.of(0L, 0L, 0L, 0L, 0L, 0L, 0L, 2L, 1L, 0L), summary.distribution());

        service.saveRating(2L, ANIME_7, null);
        WebRatingSummaryVO cleared = service.ratingSummary(ANIME_7);
        assertEquals(new BigDecimal("8.0"), cleared.average());
        assertEquals(2, cleared.count());
        assertEquals(List.of(0L, 0L, 0L, 0L, 0L, 0L, 0L, 2L, 0L, 0L), cleared.distribution());
    }

    @Test
    void emptySummaryIsNullAverageAndZeroDistribution() {
        WebRatingSummaryVO summary = service.ratingSummary(ANIME_7);

        assertNull(summary.average());
        assertEquals(0, summary.count());
        assertEquals(10, summary.distribution().size());
        assertTrue(summary.distribution().stream().allMatch(value -> value == 0L));
    }

    @Test
    void hiddenOrMissingWorkIsRejectedForReadsWritesAndSummary() {
        for (CatalogTarget target : List.of(ANIME_8, ANIME_999)) {
            assertEquals("作品不存在或未公开",
                    assertThrows(BusinessException.class, () -> service.get(1L, target)).getMessage());
            assertEquals("作品不存在或未公开",
                    assertThrows(BusinessException.class, () -> service.saveStatus(1L, target, "WANT")).getMessage());
            assertEquals("作品不存在或未公开",
                    assertThrows(BusinessException.class, () -> service.saveRating(1L, target, 8)).getMessage());
            assertEquals("作品不存在或未公开",
                    assertThrows(BusinessException.class, () -> service.ratingSummary(target)).getMessage());
        }
        assertEquals(0, count());
    }

    @Test
    void sameNumericIdStaysIndependentAcrossAnimeAndBook() {
        service.saveStatus(1L, ANIME_7, "DONE");
        service.saveRating(1L, ANIME_7, 10);
        service.saveStatus(1L, BOOK_7, "DROPPED");
        service.saveRating(1L, BOOK_7, 3);

        assertEquals(new WebCollectionVO("DONE", 10), service.get(1L, ANIME_7));
        assertEquals(new WebCollectionVO("DROPPED", 3), service.get(1L, BOOK_7));
        assertEquals(1, service.ratingSummary(ANIME_7).count());
        assertEquals(new BigDecimal("10.0"), service.ratingSummary(ANIME_7).average());
        assertEquals(new BigDecimal("3.0"), service.ratingSummary(BOOK_7).average());
    }

    @Test
    void accountsRemainIsolated() {
        service.saveStatus(1L, ANIME_7, "WANT");
        assertEquals(new WebCollectionVO(null, null), service.get(2L, ANIME_7));

        service.saveStatus(2L, ANIME_7, "DOING");
        service.saveRating(2L, ANIME_7, 6);

        assertEquals(new WebCollectionVO("WANT", null), service.get(1L, ANIME_7));
        assertEquals(new WebCollectionVO("DOING", 6), service.get(2L, ANIME_7));
        assertEquals(1, service.ratingSummary(ANIME_7).count());
    }

    @Test
    void concurrentDuplicateRequestsKeepOneCollection() throws Exception {
        try (var pool = Executors.newFixedThreadPool(4)) {
            var start = new CountDownLatch(1);
            List<java.util.concurrent.Future<WebCollectionVO>> futures = new ArrayList<>();
            for (int index = 0; index < 4; index++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return service.saveStatus(1L, ANIME_7, "WANT");
                }));
            }
            start.countDown();
            for (var future : futures) {
                assertEquals("WANT", future.get(15, TimeUnit.SECONDS).status());
            }
        }
        assertEquals(1, count(), "并发收藏只能产生一条记录");
        service.saveRating(1L, ANIME_7, 7);
        assertEquals(7, service.get(1L, ANIME_7).rating());
    }

    @Test
    void databaseChecksRejectInvalidRatingAndStatus() {
        service.saveStatus(1L, ANIME_7, "WANT");

        assertThrows(DataIntegrityViolationException.class,
                () -> db.update("UPDATE user_collection SET rating = 0 WHERE user_id = 1"));
        assertThrows(DataIntegrityViolationException.class,
                () -> db.update("UPDATE user_collection SET rating = 11 WHERE user_id = 1"));
        assertThrows(DataIntegrityViolationException.class,
                () -> db.update("UPDATE user_collection SET status = 'WATCHING' WHERE user_id = 1"));
        assertThrows(DataIntegrityViolationException.class,
                () -> db.update("UPDATE user_collection SET target_type = 'MUSIC' WHERE user_id = 1"));
    }

    private void rate(long userId, int rating) {
        service.saveStatus(userId, ANIME_7, "DONE");
        service.saveRating(userId, ANIME_7, rating);
    }

    private int count() {
        return db.queryForObject("SELECT count(*) FROM user_collection", Integer.class);
    }
}
