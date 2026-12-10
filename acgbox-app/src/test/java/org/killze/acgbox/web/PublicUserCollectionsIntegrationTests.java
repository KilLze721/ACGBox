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
import org.killze.acgbox.vo.web.WebCollectionPageVO;
import org.killze.acgbox.vo.web.WebCollectionPrivateVO;
import org.killze.acgbox.vo.web.WebCollectionRowVO;
import org.killze.acgbox.vo.web.WebPublicProfileVO;
import org.killze.acgbox.web.mapper.PublicUserMapper;
import org.killze.acgbox.web.service.PublicUserService;
import org.killze.acgbox.web.service.impl.PublicUserServiceImpl;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 个人主页与收藏列表的真实 PostgreSQL 集成测试。
 *
 * 只在显式提供隔离测试库端口时运行；使用独立的 acgbox_profcol_test 数据库、
 * 现有增量脚本和两个测试账号，不读取生产配置或业务库。
 */
@EnabledIfEnvironmentVariable(named = "ACGBOX_TEST_PROFCOL_PG_PORT", matches = "[0-9]+")
class PublicUserCollectionsIntegrationTests {

    private static final LocalDateTime BASE_TIME = LocalDateTime.of(2026, 12, 1, 10, 0);

    private JdbcTemplate db;
    private PublicUserService service;

    @BeforeEach
    void setUp() throws Exception {
        var dataSource = new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:"
                + Integer.parseInt(System.getenv("ACGBOX_TEST_PROFCOL_PG_PORT")) + "/acgbox_profcol_test",
                "acgbox_test", "acgbox_profcol_test");
        db = new JdbcTemplate(dataSource);
        db.execute("""
                CREATE TABLE IF NOT EXISTS user_account (
                    id bigint PRIMARY KEY, username varchar(50) NOT NULL, email varchar(254),
                    email_verified_at timestamp, role varchar(20) NOT NULL,
                    enabled boolean NOT NULL DEFAULT true, token_version bigint NOT NULL DEFAULT 0
                )
                """);
        db.execute("""
                CREATE TABLE IF NOT EXISTS anime (
                    id integer PRIMARY KEY, name varchar(200) NOT NULL, cover_image_url varchar(500)
                )
                """);
        db.execute("""
                CREATE TABLE IF NOT EXISTS book (
                    id integer PRIMARY KEY, name varchar(200) NOT NULL, cover_image_url varchar(500)
                )
                """);
        db.execute("""
                CREATE TABLE IF NOT EXISTS work_visibility (
                    target_type varchar(16) NOT NULL, target_id integer NOT NULL,
                    is_public boolean NOT NULL DEFAULT true,
                    PRIMARY KEY (target_type, target_id)
                )
                """);
        new ResourceDatabasePopulator(new FileSystemResource("../sql/20261204_create_user_profile.sql"))
                .execute(dataSource);
        new ResourceDatabasePopulator(new FileSystemResource("../sql/20261205_add_user_collection_visibility.sql"))
                .execute(dataSource);
        new ResourceDatabasePopulator(new FileSystemResource("../sql/20261206_create_user_collection.sql"))
                .execute(dataSource);
        db.execute("TRUNCATE user_collection, user_profile, work_visibility, anime, book, user_account");
        db.update("""
                INSERT INTO user_account (id, username, role) VALUES
                    (1, 'box_0001', 'USER'), (2, 'box_0002', 'USER'), (3, 'box_0003', 'USER')
                """);
        db.update("""
                INSERT INTO user_profile (user_id, nickname, avatar_url, bio, collection_public) VALUES
                    (1, '一号', 'https://img.example.invalid/1.png', '简介一', false),
                    (2, '二号', 'https://img.example.invalid/2.png', '简介二', false)
                """);
        for (int id = 1; id <= 25; id++) {
            db.update("INSERT INTO anime (id, name, cover_image_url) VALUES (?, ?, ?)",
                    id, "动画" + id, "https://img.example.invalid/anime" + id + ".png");
        }
        db.update("INSERT INTO anime (id, name) VALUES (99, '隐藏动画')");
        for (int id = 1; id <= 3; id++) {
            db.update("INSERT INTO book (id, name) VALUES (?, ?)", id, "书籍" + id);
        }
        db.update("INSERT INTO work_visibility (target_type, target_id, is_public) VALUES ('ANIME', 99, false)");

        Configuration configuration = new Configuration(new Environment(
                "profcol", new SpringManagedTransactionFactory(), dataSource));
        configuration.setMapUnderscoreToCamelCase(true);
        try (var xml = Resources.getResourceAsStream("mapper/PublicUserMapper.xml")) {
            new XMLMapperBuilder(xml, configuration, "mapper/PublicUserMapper.xml",
                    configuration.getSqlFragments()).parse();
        }
        var session = new SqlSessionTemplate(new SqlSessionFactoryBuilder().build(configuration));
        service = new PublicUserServiceImpl(session.getMapper(PublicUserMapper.class));
    }

    @Test
    void privateByDefaultAndSwitchTakesEffectImmediately() {
        collect(1, "ANIME", 1, "DONE", 8);
        collect(1, "BOOK", 1, "WANT", null);
        collect(1, "ANIME", 99, "DONE", 7);

        WebPublicProfileVO profile = service.profile(1);
        assertEquals("box_0001", profile.username());
        assertEquals("一号", profile.nickname());
        assertEquals("https://img.example.invalid/1.png", profile.avatarUrl());

        assertFalse(assertInstanceOf(WebCollectionPrivateVO.class,
                service.publicCollections(1, 1, null, null)).visible());

        setCollectionPublic(1, true);
        WebCollectionPageVO publicPage = assertInstanceOf(WebCollectionPageVO.class,
                service.publicCollections(1, 1, null, null));
        assertTrue(publicPage.visible());
        assertEquals(2L, publicPage.total(), "公开列表只统计可公开作品");
        assertEquals(2, publicPage.rows().size());

        WebCollectionPageVO ownPage = assertInstanceOf(WebCollectionPageVO.class,
                service.ownCollections(1, 1, null, null));
        assertEquals(3L, ownPage.total());
        WebCollectionRowVO hidden = ownPage.rows().stream()
                .filter(row -> row.targetId().equals(99L)).findFirst().orElseThrow();
        assertFalse(hidden.available());
        assertNull(hidden.name());
        assertNull(hidden.coverUrl());

        setCollectionPublic(1, false);
        assertFalse(assertInstanceOf(WebCollectionPrivateVO.class,
                service.publicCollections(1, 1, null, null)).visible(), "关闭公开后刷新立即生效");
        assertEquals("一号", service.profile(1).nickname());
    }

    @Test
    void filtersCombineTypeAndStatusAndSeparateIdenticalNumericIds() {
        collect(1, "ANIME", 1, "WANT", 5);
        collect(1, "ANIME", 2, "DONE", 8);
        collect(1, "BOOK", 1, "WANT", 7);
        collect(1, "BOOK", 2, "DOING", null);
        setCollectionPublic(1, true);

        WebCollectionPageVO animeWant = assertInstanceOf(WebCollectionPageVO.class,
                service.publicCollections(1, 1, "ANIME", "WANT"));
        assertEquals(1L, animeWant.total());
        assertEquals("ANIME", animeWant.rows().getFirst().targetType());
        assertEquals(1L, animeWant.rows().getFirst().targetId());

        WebCollectionPageVO bookWant = assertInstanceOf(WebCollectionPageVO.class,
                service.publicCollections(1, 1, "BOOK", "WANT"));
        assertEquals(1L, bookWant.total());
        assertEquals("BOOK", bookWant.rows().getFirst().targetType());
        assertEquals(1L, bookWant.rows().getFirst().targetId());

        WebCollectionPageVO done = assertInstanceOf(WebCollectionPageVO.class,
                service.publicCollections(1, 1, null, "DONE"));
        assertEquals(1L, done.total());
        assertEquals(2L, done.rows().getFirst().targetId());
    }

    @Test
    void paginationIsStableWhenCreatedAtIsEqual() {
        for (int id = 1; id <= 25; id++) {
            collect(1, "ANIME", id, "DONE", null);
        }
        collect(1, "BOOK", 1, "WANT", null);
        collect(1, "BOOK", 2, "WANT", null);
        setCollectionPublic(1, true);

        WebCollectionPageVO first = assertInstanceOf(WebCollectionPageVO.class,
                service.publicCollections(1, 1, null, null));
        WebCollectionPageVO second = assertInstanceOf(WebCollectionPageVO.class,
                service.publicCollections(1, 2, null, null));

        assertEquals(27L, first.total());
        assertEquals(2, first.totalPages());
        assertEquals(20, first.rows().size());
        assertEquals(7, second.rows().size());
        assertEquals("ANIME", first.rows().getFirst().targetType());
        assertEquals(1L, first.rows().getFirst().targetId());
        assertEquals(20L, first.rows().getLast().targetId());
        assertEquals(21L, second.rows().getFirst().targetId());
        assertEquals("BOOK", second.rows().getLast().targetType());
        assertEquals(2L, second.rows().getLast().targetId());
        assertTrue(first.rows().stream().noneMatch(row -> second.rows().contains(row)));
        assertEquals(BASE_TIME, first.rows().getFirst().createdAt());
    }

    @Test
    void statusAndRatingUpdatesKeepCreatedAt() {
        collect(1, "ANIME", 1, "WANT", null);
        db.update("""
                UPDATE user_collection SET status = 'DONE', rating = 9, updated_at = statement_timestamp()
                WHERE user_id = 1 AND target_type = 'ANIME' AND target_id = 1
                """);

        WebCollectionPageVO page = assertInstanceOf(WebCollectionPageVO.class,
                service.ownCollections(1, 1, null, null));
        WebCollectionRowVO row = page.rows().getFirst();

        assertEquals("DONE", row.status());
        assertEquals(9, row.rating());
        assertEquals(BASE_TIME, row.createdAt(), "改状态和评分不能改变首次收藏时间");
    }

    @Test
    void hiddenAndDeletedWorksStayForOwnerButNotPublic() {
        collect(1, "ANIME", 1, "DONE", 8);
        collect(1, "ANIME", 99, "DONE", 7);
        collect(1, "ANIME", 77, "WANT", null);
        setCollectionPublic(1, true);

        WebCollectionPageVO publicPage = assertInstanceOf(WebCollectionPageVO.class,
                service.publicCollections(1, 1, null, null));
        assertEquals(1L, publicPage.total());
        assertEquals(1, publicPage.rows().size());
        assertTrue(publicPage.rows().getFirst().available());

        WebCollectionPageVO ownPage = assertInstanceOf(WebCollectionPageVO.class,
                service.ownCollections(1, 1, null, null));
        assertEquals(3L, ownPage.total());
        assertTrue(ownPage.rows().stream()
                .filter(row -> !row.available())
                .allMatch(row -> row.name() == null && row.coverUrl() == null));
        assertEquals(2, ownPage.rows().stream().filter(row -> !row.available()).count());
    }

    @Test
    void accountsStayIsolatedAndVisibilityIsCheckedPerAccount() {
        collect(1, "ANIME", 1, "DONE", 8);
        collect(2, "ANIME", 2, "DONE", 6);
        setCollectionPublic(1, true);

        WebCollectionPageVO first = assertInstanceOf(WebCollectionPageVO.class,
                service.publicCollections(1, 1, null, null));
        assertEquals(1L, first.total());
        assertEquals(1L, first.rows().getFirst().targetId());

        assertFalse(assertInstanceOf(WebCollectionPrivateVO.class,
                service.publicCollections(2, 1, null, null)).visible());

        setCollectionPublic(2, true);
        WebCollectionPageVO second = assertInstanceOf(WebCollectionPageVO.class,
                service.publicCollections(2, 1, null, null));
        assertEquals(1L, second.total());
        assertEquals(2L, second.rows().getFirst().targetId());
    }

    @Test
    void missingOrDisabledAccountCannotBeViewed() {
        assertEquals("用户不存在或已被禁用",
                assertThrows(BusinessException.class, () -> service.profile(99)).getMessage());
        assertEquals("用户不存在或已被禁用",
                assertThrows(BusinessException.class, () -> service.publicCollections(99, 1, null, null)).getMessage());

        db.update("UPDATE user_account SET enabled = false WHERE id = 1");
        assertEquals("用户不存在或已被禁用",
                assertThrows(BusinessException.class, () -> service.profile(1)).getMessage());
        assertEquals("用户不存在或已被禁用",
                assertThrows(BusinessException.class, () -> service.publicCollections(1, 1, null, null)).getMessage());
    }

    @Test
    void accountWithoutProfileRowStillHasPublicUsername() {
        WebPublicProfileVO profile = service.profile(3);

        assertEquals("box_0003", profile.username());
        assertNull(profile.nickname());
        assertNull(profile.avatarUrl());
        assertNull(profile.bio());
    }

    private void collect(long userId, String targetType, long targetId, String status, Integer rating) {
        db.update("""
                INSERT INTO user_collection (user_id, target_type, target_id, status, rating, created_at)
                VALUES (?, ?, ?, ?, CAST(? AS smallint), ?)
                """, userId, targetType, targetId, status, rating, BASE_TIME);
    }

    private void setCollectionPublic(long userId, boolean visible) {
        db.update("UPDATE user_profile SET collection_public = ? WHERE user_id = ?", visible, userId);
    }
}
