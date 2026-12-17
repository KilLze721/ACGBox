package org.killze.acgbox.web.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.killze.acgbox.config.MeilisearchConfig.MeilisearchConnection;
import org.killze.acgbox.dto.web.PublicCatalogPageDTO;
import org.killze.acgbox.entity.content.Alias;
import org.killze.acgbox.entity.content.Tag;
import org.killze.acgbox.entity.content.TagRelation;
import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.mapper.AliasMapper;
import org.killze.acgbox.mapper.TagMapper;
import org.killze.acgbox.mapper.TagRelationMapper;
import org.killze.acgbox.service.AdaptationTypeService;
import org.killze.acgbox.service.BookTypeService;
import org.killze.acgbox.service.BroadcastTypeService;
import org.killze.acgbox.service.impl.CatalogNameInitialPage;
import org.killze.acgbox.vo.common.PageVO;
import org.killze.acgbox.vo.content.TagVO;
import org.killze.acgbox.vo.web.PublicCatalogVO.Anime;
import org.killze.acgbox.vo.web.PublicCatalogVO.AnimeDetail;
import org.killze.acgbox.vo.web.PublicCatalogVO.AnimeFilters;
import org.killze.acgbox.vo.web.PublicCatalogVO.Book;
import org.killze.acgbox.vo.web.PublicCatalogVO.BookDetail;
import org.killze.acgbox.vo.web.PublicCatalogVO.BookFilters;
import org.killze.acgbox.vo.web.PublicCatalogVO.Company;
import org.killze.acgbox.vo.web.PublicCatalogVO.Link;
import org.killze.acgbox.vo.web.PublicCatalogVO.Option;
import org.killze.acgbox.vo.web.PublicCatalogVO.Person;
import org.killze.acgbox.vo.web.PublicCatalogVO.RelatedWork;
import org.killze.acgbox.web.mapper.PublicCatalogMapper;
import org.killze.acgbox.mapper.CatalogSourceMapper.RelationRow;
import org.killze.acgbox.web.mapper.PublicCatalogMapper.WorkRow;
import org.killze.acgbox.web.mapper.UserCollectionMapper;
import org.killze.acgbox.web.mapper.UserCollectionMapper.PageStateRow;
import org.killze.acgbox.web.mapper.UserCollectionMapper.RatingSummaryRow;
import org.killze.acgbox.web.service.PublicCatalogService;
import org.killze.acgbox.web.service.RatingCacheService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.Year;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 用户端目录仅从已公开的分页结果组装展示字段。 */
@Service
public class PublicCatalogServiceImpl implements PublicCatalogService {
    private static final List<Option> ANIME_STATUSES = List.of(
            new Option(1L, "未放送"), new Option(2L, "放送中"), new Option(3L, "已完结"), new Option(4L, "其他"));
    private static final List<Option> BOOK_STATUSES = List.of(new Option(0L, "其他"), new Option(1L, "未发表"),
            new Option(2L, "连载中"), new Option(3L, "已完结"), new Option(4L, "暂停中"), new Option(5L, "已终止"));

    private final PublicCatalogMapper catalogMapper;
    private final AliasMapper aliasMapper;
    private final TagRelationMapper tagRelationMapper;
    private final TagMapper tagMapper;
    private final AdaptationTypeService adaptationTypeService;
    private final BroadcastTypeService broadcastTypeService;
    private final BookTypeService bookTypeService;
    private final UserCollectionMapper collectionMapper;
    private final RatingCacheService ratingCache;
    private final MeilisearchConnection search;

    public PublicCatalogServiceImpl(PublicCatalogMapper catalogMapper, AliasMapper aliasMapper, TagRelationMapper tagRelationMapper,
                                TagMapper tagMapper, AdaptationTypeService adaptationTypeService,
                                BroadcastTypeService broadcastTypeService, BookTypeService bookTypeService,
                                UserCollectionMapper collectionMapper, RatingCacheService ratingCache,
                                Optional<MeilisearchConnection> search) {
        this.search = search.orElse(null);
        this.catalogMapper = catalogMapper;
        this.aliasMapper = aliasMapper;
        this.tagRelationMapper = tagRelationMapper;
        this.tagMapper = tagMapper;
        this.adaptationTypeService = adaptationTypeService;
        this.broadcastTypeService = broadcastTypeService;
        this.bookTypeService = bookTypeService;
        this.collectionMapper = collectionMapper;
        this.ratingCache = ratingCache;
    }

    /** 游客动画目录，收藏筛选只允许 ALL。 */
    @Override
    public PageVO<Anime> pageAnime(PublicCatalogPageDTO dto) {
        return pageAnime(dto, null);
    }

    /** 登录动画目录，额外返回当前账号收藏状态和个人评分。 */
    @Override
    public PageVO<Anime> pageAnime(PublicCatalogPageDTO dto, Long userId) {
        return page(dto, true, userId, (w, r) -> new Anime(w.id(), w.name(), r.aliases(), w.coverImageUrl(), w.status(), w.workDate(),
                option(w.typeId(), w.typeName()), option(w.adaptationTypeId(), w.adaptationTypeName()), r.tags(), r.persons(),
                r.companies(), option(w.regionId(), w.regionName()), average(r), ratingCount(r),
                stateStatus(r), stateRating(r)));
    }

    /** 游客书籍目录，收藏筛选只允许 ALL。 */
    @Override
    public PageVO<Book> pageBook(PublicCatalogPageDTO dto) {
        return pageBook(dto, null);
    }

    /** 登录书籍目录，额外返回当前账号收藏状态和个人评分。 */
    @Override
    public PageVO<Book> pageBook(PublicCatalogPageDTO dto, Long userId) {
        return page(dto, false, userId, (w, r) -> new Book(w.id(), w.name(), r.aliases(), w.coverImageUrl(), w.status(), w.workDate(),
                option(w.typeId(), w.typeName()), option(w.adaptationTypeId(), w.adaptationTypeName()), r.tags(), r.persons(),
                r.companies(), option(w.regionId(), w.regionName()), average(r), ratingCount(r),
                stateStatus(r), stateRating(r)));
    }

    /** 读取单部公开动画，并使用与目录相同的关联展示规则。 */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AnimeDetail detailAnime(Long id) {
        return detail(id, true, (w, r) -> new AnimeDetail(w.id(), w.name(), r.aliases(), w.coverImageUrl(), w.status(),
                w.workDate(), option(w.typeId(), w.typeName()), option(w.adaptationTypeId(), w.adaptationTypeName()),
                r.tags(), r.persons(), r.companies(), option(w.regionId(), w.regionName()), w.description(),
                option(w.seriesId(), w.seriesName()), externalLinks("ANIME", id), relatedWorks(w.seriesId(), true, id),
                w.episodeCount()));
    }

    /** 读取单部公开书籍，并在同一快照中查询关联。 */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public BookDetail detailBook(Long id) {
        return detail(id, false, (w, r) -> new BookDetail(w.id(), w.name(), r.aliases(), w.coverImageUrl(), w.status(),
                w.workDate(), option(w.typeId(), w.typeName()), option(w.adaptationTypeId(), w.adaptationTypeName()),
                r.tags(), r.persons(), r.companies(), option(w.regionId(), w.regionName()), w.description(),
                option(w.seriesId(), w.seriesName()), externalLinks("BOOK", id), relatedWorks(w.seriesId(), false, id),
                w.volumeCount(), w.chapterCount()));
    }

    /** 查不到公开作品时不查询附属资料，避免区分隐藏和不存在。 */
    private <T> T detail(Long id, boolean anime, BiFunction<WorkRow, Relations, T> view) {
        WorkRow row = catalogMapper.selectDetail(anime, id);
        return row == null ? null : buildRows(List.of(row), anime ? "ANIME" : "BOOK", view).getFirst();
    }

    /** 仅输出可直接打开的 HTTP(S) 绝对链接，保留数据库排序。 */
    private List<Link> externalLinks(String type, Long id) {
        return catalogMapper.selectExternalLinks(type, id).stream().filter(link -> {
            try {
                URI uri = URI.create(link.url());
                return uri.getHost() != null && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()));
            } catch (IllegalArgumentException e) {
                return false;
            }
        }).toList();
    }

    /** 同系列按日期升序，日期相同或未知时按类型和 ID 稳定排序。 */
    private List<RelatedWork> relatedWorks(Long seriesId, boolean anime, Long id) {
        if (seriesId == null) return List.of();
        var animations = catalogMapper.selectRelatedWorks(true, seriesId, anime ? id : null).stream()
                .map(w -> new RelatedWork(w.id(), "ANIME", w.name(), w.coverImageUrl(), w.workDate(),
                        option(w.typeId(), w.typeName()), null, null));
        var books = catalogMapper.selectRelatedWorks(false, seriesId, anime ? null : id).stream()
                .map(w -> new RelatedWork(w.id(), "BOOK", w.name(), w.coverImageUrl(), null, null,
                        w.workDate(), option(w.typeId(), w.typeName())));
        return Stream.concat(animations, books)
                .sorted(Comparator.comparing((RelatedWork work) -> work.airDate() != null ? work.airDate() : work.publishDate(),
                        Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(RelatedWork::targetType)
                        .thenComparing(RelatedWork::id)).toList();
    }

    /** 复用字典排序，年份和标签限定为公开动画。 */
    @Override
    public AnimeFilters animeFilters() {
        var types = broadcastTypeService.listBroadcastTypes().stream().map(v -> new Option(v.getId(), v.getName())).toList();
        var years = catalogMapper.selectYears(true);
        return new AnimeFilters(types, adaptations(), ANIME_STATUSES, years.stream().filter(Objects::nonNull).toList(),
                years.contains(null), CatalogNameInitialPage.tagViews(catalogMapper.selectFilterTags(true).stream()),
                catalogMapper.selectFilterRegions(true));
    }

    /** 复用字典排序，年份和标签限定为公开书籍。 */
    @Override
    public BookFilters bookFilters() {
        var types = bookTypeService.listBookTypes().stream().map(v -> new Option(v.getId(), v.getName())).toList();
        var years = catalogMapper.selectYears(false);
        return new BookFilters(types, adaptations(), BOOK_STATUSES, years.stream().filter(Objects::nonNull).toList(),
                years.contains(null), CatalogNameInitialPage.tagViews(catalogMapper.selectFilterTags(false).stream()),
                catalogMapper.selectFilterRegions(false));
    }

    /** 先在数据库筛选、计数和分页，再按类型批量查询当前页的摘要、社区评分和个人状态。 */
    private <T> PageVO<T> page(PublicCatalogPageDTO dto, boolean anime, Long userId,
                               BiFunction<WorkRow, Relations, T> view) {
        Year year = validate(dto, anime);
        String filter = validateCollectionFilter(dto.getCollectionFilter());
        if (!"ALL".equals(filter) && userId == null) {
            throw new BusinessException("请先登录后使用收藏筛选");
        }
        dto.setCollectionFilter(filter);
        String keyword = dto.getKeyword() == null ? "" : dto.getKeyword().strip();
        String candidates = CatalogSearch.candidates(search, anime, keyword);
        String pattern = keyword.isEmpty() || candidates != null ? null
                : "%" + keyword.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        var request = new Page<WorkRow>(dto.getPageNum(), dto.getPageSize());
        // 候选表参与计数，禁止分页插件改写或移除关联。
        if (candidates != null) {
            request.setOptimizeCountSql(false);
        }
        var page = catalogMapper.selectPage(request, anime, dto, new PublicCatalogMapper.Keyword(pattern, candidates),
                year == null ? null : year.atDay(1), year == null ? null : year.atMonth(12).atEndOfMonth(), userId);
        List<T> rows;
        if (page.getRecords().isEmpty()) {
            rows = List.of();
        } else {
            String type = anime ? "ANIME" : "BOOK";
            List<Long> ids = page.getRecords().stream().map(WorkRow::id).toList();
            Map<Long, RatingView> ratings = ratingCache.summaries(type, ids).entrySet().stream()
                    .collect(Collectors.toMap(Map.Entry::getKey,
                            entry -> new RatingView(entry.getValue().averageRating(), entry.getValue().ratingCount())));
            Map<Long, PageState> states = userId == null ? Map.of()
                    : collectionMapper.selectPageStates(userId, type, ids).stream()
                    .collect(Collectors.toMap(PageStateRow::targetId,
                            row -> new PageState(row.status(), row.rating())));
            rows = buildRows(page.getRecords(), type, view, ratings, states);
        }
        return PageVO.<T>builder().pageNum(page.getCurrent()).pageSize(page.getSize()).total(page.getTotal())
                .pages(page.getPages()).rows(rows).build();
    }

    /** 多条关系只按当前页作品 ID 查询，不逐部读取详情。 */
    private <T> List<T> buildRows(List<WorkRow> works, String type, BiFunction<WorkRow, Relations, T> view) {
        return buildRows(works, type, view, Map.of(), Map.of());
    }

    /** 目录页额外合并批量评分和本人状态；详情调用上面的重载，保持原有展示字段。 */
    private <T> List<T> buildRows(List<WorkRow> works, String type, BiFunction<WorkRow, Relations, T> view,
                                  Map<Long, RatingView> ratings, Map<Long, PageState> states) {
        var ids = works.stream().map(WorkRow::id).toList();
        var aliases = aliasMapper.selectList(new LambdaQueryWrapper<Alias>().eq(Alias::getTargetType, type)
                .in(Alias::getTargetId, ids).orderByAsc(Alias::getSortOrder).orderByAsc(Alias::getId)).stream()
                .collect(Collectors.groupingBy(Alias::getTargetId, Collectors.mapping(Alias::getAliasName, Collectors.toList())));
        var persons = catalogMapper.selectPersons(type, ids).stream().collect(Collectors.groupingBy(RelationRow::workId,
                Collectors.mapping(r -> new Person(r.id(), r.name(), r.role()), Collectors.toList())));
        var companies = catalogMapper.selectCompanies(type, ids).stream().collect(Collectors.groupingBy(RelationRow::workId,
                Collectors.mapping(r -> new Company(r.id(), r.name(), r.role()), Collectors.toList())));
        var tagRelations = tagRelationMapper.selectList(new LambdaQueryWrapper<TagRelation>()
                .eq(TagRelation::getTargetType, type).in(TagRelation::getTargetId, ids));
        var tagIds = tagRelations.stream().map(TagRelation::getTagId).collect(Collectors.toSet());
        var tags = (tagIds.isEmpty() ? List.<Tag>of() : tagMapper.selectByIds(tagIds)).stream()
                .collect(Collectors.toMap(Tag::getId, Function.identity()));
        var tagsByWork = tagRelations.stream().collect(Collectors.groupingBy(TagRelation::getTargetId,
                Collectors.mapping(rel -> tags.get(rel.getTagId()), Collectors.toList())));
        return works.stream().map(w -> view.apply(w, new Relations(aliases.getOrDefault(w.id(), List.of()),
                CatalogNameInitialPage.tagViews(tagsByWork.getOrDefault(w.id(), List.of()).stream().filter(Objects::nonNull)),
                persons.getOrDefault(w.id(), List.of()), companies.getOrDefault(w.id(), List.of()),
                ratings.get(w.id()), states.get(w.id())))).toList();
    }

    /** 校验分页和字典 ID，解析年份并为排序与多标签补齐默认语义。 */
    private Year validate(PublicCatalogPageDTO dto, boolean anime) {
        if (dto.getPageNum() == null || dto.getPageNum() < 1) throw new BusinessException("pageNum 必须大于等于 1");
        if (dto.getPageSize() == null || dto.getPageSize() < 1 || dto.getPageSize() > 100) {
            throw new BusinessException("pageSize 必须在 1 到 100 之间");
        }
        validateId(dto.getAdaptationTypeId(), "adaptationTypeId");
        validateId(dto.getRegionId(), "regionId");
        validateId(dto.getBroadcastTypeId(), "broadcastTypeId");
        validateId(dto.getBookTypeId(), "bookTypeId");
        if (dto.getStatus() != null && (anime ? ANIME_STATUSES : BOOK_STATUSES).stream().noneMatch(s -> s.id().equals(dto.getStatus()))) {
            throw new BusinessException("status 不支持此值");
        }
        if (dto.getTagIds() != null) {
            if (dto.getTagIds().stream().anyMatch(Objects::isNull)) throw new BusinessException("tagIds 不能为空项");
            dto.setTagIds(dto.getTagIds().stream().distinct().toList());
            dto.getTagIds().forEach(id -> validateId(id, "tagIds"));
        }
        if (dto.getSortBy() != null && !Set.of("DATE", "NAME", "RELEVANCE").contains(dto.getSortBy())) {
            throw new BusinessException("sortBy 仅支持 DATE、NAME 或 RELEVANCE");
        }
        if (dto.getSortDirection() != null && !Set.of("ASC", "DESC").contains(dto.getSortDirection())) {
            throw new BusinessException("sortDirection 仅支持 ASC 或 DESC");
        }
        String year = dto.getYear();
        if (year == null || "UNKNOWN".equals(year)) return null;
        if (!year.matches("[0-9]{4}") || "0000".equals(year)) throw new BusinessException("year 必须为四位年份或 UNKNOWN");
        return Year.parse(year);
    }

    /** 字典与标签使用 PostgreSQL 正整数主键。 */
    private void validateId(Long id, String field) {
        if (id != null && (id < 1 || id > Integer.MAX_VALUE)) throw new BusinessException(field + " 必须为有效的正整数 ID");
    }

    /** 公开字典只输出选项 ID 和名称。 */
    private List<Option> adaptations() {
        return adaptationTypeService.listAdaptationTypes().stream().map(v -> new Option(v.getId(), v.getName())).toList();
    }

    /** 缺少字典记录时保留空值。 */
    private Option option(Long id, String name) {
        return id == null ? null : new Option(id, name);
    }

    /** 收藏筛选取值固定；省略或空白按 ALL 处理。 */
    private String validateCollectionFilter(String value) {
        if (value == null || value.isBlank()) {
            return "ALL";
        }
        if (!Set.of("ALL", "COLLECTED", "UNCOLLECTED").contains(value)) {
            throw new BusinessException("collectionFilter 必须为 ALL、COLLECTED 或 UNCOLLECTED");
        }
        return value;
    }

    private BigDecimal average(Relations relations) {
        return relations.rating() == null ? null : relations.rating().average();
    }

    private long ratingCount(Relations relations) {
        return relations.rating() == null ? 0L : relations.rating().count();
    }

    private String stateStatus(Relations relations) {
        return relations.state() == null ? null : relations.state().status();
    }

    private Integer stateRating(Relations relations) {
        return relations.state() == null ? null : relations.state().rating();
    }

    /** 一部作品的展示关联，不带内部排序和后台字段。 */
    private record Relations(List<String> aliases, List<TagVO> tags, List<Person> persons,
                             List<Company> companies, RatingView rating, PageState state) { }

    /** 当前页社区评分摘要。 */
    private record RatingView(BigDecimal average, long count) { }

    /** 当前页本人收藏状态和个人评分。 */
    private record PageState(String status, Integer rating) { }
}
