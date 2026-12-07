package org.killze.acgbox.web.service;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.vo.web.CommentPageVO;
import org.killze.acgbox.vo.web.WebCommentVO;
import org.killze.acgbox.web.mapper.PublicCatalogMapper;
import org.killze.acgbox.web.mapper.WorkCommentMapper;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 评论在真实 PostgreSQL 上的迁移、分页、作品隔离、隐藏和作者删除测试。
 *
 * 仅在显式提供隔离测试库端口时运行，使用独立 acgbox_comment_test 库；
 * 不连接业务库，限流 Redis 使用模拟对象。
 */
@EnabledIfEnvironmentVariable(named = "ACGBOX_TEST_COMMENT_PG_PORT", matches = "[0-9]+")
class CommentServiceIntegrationTests {

    private static final LocalDateTime BASE_TIME = LocalDateTime.of(2026, 12, 7, 10, 0);

    private JdbcTemplate db;
    private CommentService service;
    private StringRedisTemplate redis;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        var dataSource = new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:"
                + Integer.parseInt(System.getenv("ACGBOX_TEST_COMMENT_PG_PORT")) + "/acgbox_comment_test",
                "acgbox_test", "acgbox_comment_test");
        db = new JdbcTemplate(dataSource);
        db.execute("""
                CREATE TABLE IF NOT EXISTS user_account (
                    id bigint PRIMARY KEY, username varchar(50) NOT NULL, email varchar(254),
                    role varchar(20) NOT NULL, enabled boolean NOT NULL DEFAULT true,
                    token_version bigint NOT NULL DEFAULT 0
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
        new ResourceDatabasePopulator(new FileSystemResource("../sql/20261207_create_work_comment.sql"))
                .execute(dataSource);
        db.execute("TRUNCATE work_comment, user_profile, work_visibility, anime, book, user_account");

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
            db.update("INSERT INTO anime (id, name) VALUES (?, ?)", id, "动画" + id);
        }
        for (int id = 1; id <= 10; id++) {
            db.update("INSERT INTO book (id, name) VALUES (?, ?)", id, "书籍" + id);
        }
        db.update("INSERT INTO anime (id, name) VALUES (99, '隐藏动画')");
        db.update("INSERT INTO book (id, name) VALUES (11, '隐藏书籍')");
        db.update("INSERT INTO work_visibility (target_type, target_id, is_public) VALUES "
                + "('ANIME', 99, false), ('BOOK', 11, false)");

        Configuration configuration = new Configuration(new Environment(
                "comment", new SpringManagedTransactionFactory(), dataSource));
        configuration.setMapUnderscoreToCamelCase(true);
        try (var xml = Resources.getResourceAsStream("mapper/PublicCatalogMapper.xml")) {
            new XMLMapperBuilder(xml, configuration, "mapper/PublicCatalogMapper.xml",
                    configuration.getSqlFragments()).parse();
        }
        try (var xml = Resources.getResourceAsStream("mapper/WorkCommentMapper.xml")) {
            new XMLMapperBuilder(xml, configuration, "mapper/WorkCommentMapper.xml",
                    configuration.getSqlFragments()).parse();
        }
        var session = new SqlSessionTemplate(new SqlSessionFactoryBuilder().build(configuration));
        redis = mock(StringRedisTemplate.class);
        when(redis.execute(org.mockito.ArgumentMatchers.<RedisScript<Long>>any(), anyList(), anyString()))
                .thenReturn(0L);
        service = new CommentService(session.getMapper(PublicCatalogMapper.class),
                session.getMapper(WorkCommentMapper.class), redis);
    }

    @Test
    void shouldCreateCommentTableAndPaginationIndex() {
        assertEquals("work_comment",
                db.queryForObject("SELECT to_regclass('public.work_comment')::text", String.class));
        assertEquals(1, db.queryForObject("""
                SELECT COUNT(*) FROM pg_indexes
                WHERE schemaname = 'public' AND tablename = 'work_comment'
                  AND indexname = 'idx_work_comment_target_created'
                """, Integer.class));
    }

    @Test
    void shouldCreateAndListWithoutAnyCollection() {
        WebCommentVO created = service.create(1L, CatalogTarget.of("ANIME", 7L),
                "  第一行\n第二行 \n");

        assertEquals("第一行\n第二行", created.content());
        assertEquals("box_0001", created.username());
        assertEquals("一号", created.nickname());
        assertEquals("https://img.example.invalid/1.png", created.avatarUrl());
        assertEquals("1", created.authorId());

        CommentPageVO<WebCommentVO> page = service.publicComments(CatalogTarget.of("ANIME", 7L), 1);
        assertEquals(1L, page.total());
        assertEquals(1, page.rows().size());
        assertEquals(created.id(), page.rows().getFirst().id());
        assertEquals(20, page.pageSize());
    }

    @Test
    void shouldSeparateAnimeAndBookWithSameNumericId() {
        WebCommentVO anime = service.create(1L, CatalogTarget.of("ANIME", 7L), "动画评论");
        WebCommentVO book = service.create(2L, CatalogTarget.of("BOOK", 7L), "书籍评论");

        CommentPageVO<WebCommentVO> animePage = service.publicComments(CatalogTarget.of("ANIME", 7L), 1);
        CommentPageVO<WebCommentVO> bookPage = service.publicComments(CatalogTarget.of("BOOK", 7L), 1);

        assertEquals(1L, animePage.total());
        assertEquals(anime.id(), animePage.rows().getFirst().id());
        assertEquals(1L, bookPage.total());
        assertEquals(book.id(), bookPage.rows().getFirst().id());
        assertEquals("二号", bookPage.rows().getFirst().nickname());
    }

    @Test
    void shouldKeepProfileFallbackForAuthorWithoutProfile() {
        WebCommentVO created = service.create(3L, CatalogTarget.of("ANIME", 7L), "无资料");

        assertEquals("box_0003", created.username());
        assertNull(created.nickname());
        assertNull(created.avatarUrl());
    }

    @Test
    void shouldHideAndDeleteFromPublicListAndCount() {
        WebCommentVO first = service.create(1L, CatalogTarget.of("ANIME", 7L), "待隐藏");
        WebCommentVO second = service.create(2L, CatalogTarget.of("ANIME", 7L), "待删除");

        service.hide(Long.parseLong(first.id()));
        CommentPageVO<WebCommentVO> afterHide = service.publicComments(CatalogTarget.of("ANIME", 7L), 1);
        assertEquals(1L, afterHide.total(), "隐藏后公开总数同步减少");
        assertEquals(second.id(), afterHide.rows().getFirst().id());
        assertEquals(1L, service.adminComments(1, "ANIME", 7L, "VISIBLE").total());
        assertEquals(1L, service.adminComments(1, "ANIME", 7L, "HIDDEN").total());

        service.deleteOwn(2L, Long.parseLong(second.id()));
        assertEquals(0L, service.publicComments(CatalogTarget.of("ANIME", 7L), 1).total());
        assertEquals(0L, service.adminComments(1, "ANIME", 7L, null).total());
        assertEquals(1L, service.adminComments(1, "ANIME", 7L, "HIDDEN").total());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM work_comment WHERE id = ?",
                Integer.class, Long.parseLong(second.id())));
    }

    @Test
    void shouldRejectNonAuthorDeleteWithoutRemovingComment() {
        WebCommentVO created = service.create(1L, CatalogTarget.of("ANIME", 7L), "作者评论");
        long id = Long.parseLong(created.id());

        BusinessException error = assertThrows(BusinessException.class,
                () -> service.deleteOwn(2L, id));

        assertEquals("评论不存在或无权删除", error.getMessage());
        assertEquals(1L, service.publicComments(CatalogTarget.of("ANIME", 7L), 1).total());
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM work_comment WHERE id = ?",
                Integer.class, id));
    }

    @Test
    void shouldRejectReadAndWriteOnHiddenWork() {
        BusinessException read = assertThrows(BusinessException.class,
                () -> service.publicComments(CatalogTarget.of("ANIME", 99L), 1));
        assertEquals("作品不存在或未公开", read.getMessage());

        BusinessException write = assertThrows(BusinessException.class,
                () -> service.create(1L, CatalogTarget.of("BOOK", 11L), "隐藏作品评论"));
        assertEquals("作品不存在或未公开", write.getMessage());
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM work_comment", Integer.class));
    }

    @Test
    void shouldPageNewestFirstWithIdTieBreakWithoutOverlap() {
        List<Long> inserted = new ArrayList<>();
        for (int i = 0; i < 45; i++) {
            Long id = db.queryForObject("""
                    INSERT INTO work_comment (target_type, target_id, author_id, content, created_at)
                    VALUES ('ANIME', 7, ?, ?, ?) RETURNING id
                    """, Long.class, i % 2 == 0 ? 1L : 2L, "评论" + i, BASE_TIME);
            inserted.add(id);
        }
        inserted.sort((left, right) -> Long.compare(right, left));

        CommentPageVO<WebCommentVO> page1 = service.publicComments(CatalogTarget.of("ANIME", 7L), 1);
        CommentPageVO<WebCommentVO> page2 = service.publicComments(CatalogTarget.of("ANIME", 7L), 2);
        CommentPageVO<WebCommentVO> page3 = service.publicComments(CatalogTarget.of("ANIME", 7L), 3);

        assertEquals(45L, page1.total());
        assertEquals(3, page1.totalPages());
        assertEquals(20, page1.rows().size());
        assertEquals(20, page2.rows().size());
        assertEquals(5, page3.rows().size());

        List<Long> actual = new ArrayList<>();
        page1.rows().forEach(row -> actual.add(Long.parseLong(row.id())));
        page2.rows().forEach(row -> actual.add(Long.parseLong(row.id())));
        page3.rows().forEach(row -> actual.add(Long.parseLong(row.id())));
        assertEquals(inserted, actual);
        assertEquals(45, actual.stream().distinct().count());
        assertTrue(page1.rows().stream().allMatch(row -> row.createdAt().equals(BASE_TIME)));
    }

    @Test
    void shouldFilterAdminByTypeTargetAndVisibility() {
        WebCommentVO anime7 = service.create(1L, CatalogTarget.of("ANIME", 7L), "动画 7");
        WebCommentVO book7 = service.create(2L, CatalogTarget.of("BOOK", 7L), "书籍 7");
        WebCommentVO anime8 = service.create(1L, CatalogTarget.of("ANIME", 8L), "动画 8");
        service.hide(Long.parseLong(anime8.id()));

        assertEquals(2L, service.adminComments(1, null, null, null).total());
        assertEquals(1L, service.adminComments(1, "ANIME", null, null).total());
        assertEquals(1L, service.adminComments(1, "BOOK", 7L, null).total());
        assertEquals(1L, service.adminComments(1, "ANIME", 7L, "VISIBLE").total());
        assertEquals(1L, service.adminComments(1, "ANIME", null, "VISIBLE").total());
        assertEquals(1L, service.adminComments(1, "ANIME", null, "HIDDEN").total());
        assertEquals("BOOK", service.adminComments(1, null, null, "VISIBLE").rows().stream()
                .filter(row -> row.id().equals(book7.id())).findFirst().orElseThrow().targetType());
        assertFalse(service.adminComments(1, null, null, "VISIBLE").rows().stream()
                .anyMatch(row -> row.id().equals(anime8.id())));
        assertEquals(1L, service.publicComments(CatalogTarget.of("ANIME", 7L), 1).total());
        assertEquals(1L, service.publicComments(CatalogTarget.of("BOOK", 7L), 1).total());
    }
}
