package org.killze.acgbox.service.impl;

import org.killze.acgbox.exception.BusinessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.*;

import static org.killze.acgbox.service.impl.TransferWorkbook.*;

/** 追加只操作勾选的关联表，预览和提交按同一规则计算差异。 */
final class RelationAppend {
    static final String MODE = "APPEND_RELATIONS";
    private static final Map<String, String> SHEETS = Map.of("PERSON", "persons", "COMPANY", "companies",
            "TAG", "tags", "SERIES", "series", "ALIAS", "aliases", "EXTERNAL_LINK", "external_links");
    private static final Map<String, String> CATALOGS = Map.of("persons", "person", "companies", "company",
            "tags", "tag", "series", "series");
    private static final Map<String, String> TABLES = Map.of("persons", "person_relation", "companies", "company_relation",
            "tags", "tag_relation", "series", "series_item", "aliases", "alias", "external_links", "external_link");

    static Set<String> sheets(List<String> types) {
        if (types.isEmpty() || !SHEETS.keySet().containsAll(types)) throw new BusinessException("请至少选择一种有效的关联类别");
        return new TreeSet<>(types.stream().map(SHEETS::get).toList());
    }

    /** 编号仅用于连接工作表，未引用的作品不参与数据库匹配。 */
    static Parsed group(String kind, Map<String, List<ObjectNode>> tables, Problems problems) {
        Map<String, ImportRow> works = new LinkedHashMap<>();
        long count = 0;
        for (var data : tables.get("works")) {
            String key = data.path("rowKey").asText("");
            long row = data.path("_row").asLong();
            if (key.isBlank() || key.length() > 100 || works.containsKey(key)) {
                problems.error(new Issue("works", row, "rowKey", key, "编号为空、过长或重复"));
                continue;
            }
            var entries = data.putArray("entries");
            if (data.has("seriesId") || data.has("seriesName")) {
                var series = entries.addObject().put("sheet", "series").put("_row", row);
                if (data.has("seriesId")) series.set("seriesId", data.get("seriesId"));
                if (data.has("seriesName")) series.set("seriesName", data.get("seriesName"));
                count++;
            }
            works.put(key, new ImportRow(key, row, data, Map.of()));
        }
        for (var sheet : tables.keySet()) {
            if (!TABLES.containsKey(sheet)) continue;
            for (var item : tables.get(sheet)) {
                String key = item.path("rowKey").asText("");
                var work = works.get(key);
                if (work == null) problems.error(new Issue(sheet, item.path("_row").asLong(), "rowKey", key, "未找到作品编号"));
                else work.data().withArray("entries").add(item.put("sheet", sheet));
                count++;
            }
        }
        if (count > RELATION_LIMIT) throw new BusinessException("关联总数不能超过 10000 条");
        return new Parsed(kind, works.values().stream().filter(w -> !w.data().path("entries").isEmpty()).toList(), count, problems);
    }

    record Change(String key, long work, String sheet, long ref, String value, String role, long order, String label) { }
    record Plan(Map<String, Long> works, List<Change> changes, long skipped, Map<Long, PendingCatalog> pending) { }
    private record Key(long work, String sheet, long ref, String identity) { }
    private record Group(long work, String sheet) { }

    private final JdbcTemplate jdbc;
    private final String type;
    private final String table;
    private final Set<String> selected;
    private final Map<String, Map<Long, String>> names = new HashMap<>();
    private final Map<String, Map<String, Long>> ids = new HashMap<>();
    private final Map<Long, PendingCatalog> pending = new LinkedHashMap<>();
    private final Set<Key> existing = new HashSet<>();
    private final Map<Group, Long> last = new HashMap<>();
    private final Map<Long, Long> series = new HashMap<>();

    RelationAppend(JdbcTemplate jdbc, String type, List<String> types) {
        this.jdbc = jdbc;
        this.type = type;
        table = type.equals("ANIME") ? "anime" : "book";
        selected = sheets(types);
    }

    /** 提交时按固定顺序锁住本批涉及的表，避免同名插入和无唯一约束的关联并发写入。 */
    void lock() {
        Set<String> tables = new TreeSet<>(Set.of(table));
        for (String sheet : selected) {
            tables.add(TABLES.get(sheet));
            if (CATALOGS.containsKey(sheet)) tables.add(CATALOGS.get(sheet));
        }
        jdbc.execute("LOCK TABLE " + String.join(",", tables) + " IN SHARE ROW EXCLUSIVE MODE");
    }

    /** 每类资料只查一次，按名称查询时保留同名歧义标记。 */
    private void load(String catalog, List<JsonNode> rows, String idField, String nameField) {
        var byId = new HashMap<Long, String>();
        var byName = new HashMap<String, Long>();
        names.put(catalog, byId);
        ids.put(catalog, byName);
        Set<Long> numbers = new HashSet<>(Set.of(0L));
        Set<String> labels = new HashSet<>(Set.of(""));
        for (var row : rows) {
            if (row.has(idField)) numbers.add(row.path(idField).asLong(0));
            else labels.add(row.path(nameField).asText(""));
        }
        new NamedParameterJdbcTemplate(jdbc).query("SELECT id,name FROM " + catalog
                + " WHERE id IN (:ids) OR name COLLATE \"C\" IN (:names)", Map.of("ids", numbers, "names", labels), rs -> {
            long id = rs.getLong(1);
            String name = rs.getString(2);
            byId.put(id, name);
            byName.merge(name, id, (a, b) -> 0L);
        });
    }

    private long match(String catalog, JsonNode row, String idField, String nameField) {
        String name = row.path(nameField).asText("");
        if (row.has(idField)) {
            String raw = row.path(idField).asText();
            long id = raw.matches("[0-9]{1,10}") ? Long.parseLong(raw) : 0;
            String actual = names.get(catalog).get(id);
            if (id <= 0 || actual == null) throw new BusinessException("ID 无效或不存在");
            if (!name.isBlank() && !actual.equals(name)) throw new BusinessException("ID 与名称不一致");
            return id;
        }
        if (name.isBlank()) throw new BusinessException("请填写名称或 ID");
        Long id = ids.get(catalog).get(name);
        if (id != null && id == 0) throw new BusinessException("存在多条同名记录，请填写 ID：" + name);
        if (id != null) return id;
        if (catalog.equals(table)) throw new BusinessException("作品不存在：" + name);
        DataTransferServiceImpl.validatePending(catalog, name);
        long temporary = -1L - pending.size();
        pending.put(temporary, new PendingCatalog(catalog, name));
        ids.get(catalog).put(name, temporary);
        names.get(catalog).put(temporary, name);
        return temporary;
    }

    /** 加载当前关联的业务键及最大排序，不修改原有职责或排序。 */
    private void relations(Collection<Long> works) {
        if (works.isEmpty()) return;
        for (String sheet : selected) {
            boolean isSeries = sheet.equals("series");
            String columns = switch (sheet) {
                case "persons" -> "target_id,person_id,role,sort_order";
                case "companies" -> "target_id,company_id,'',sort_order";
                case "tags" -> "target_id,tag_id,'',0";
                case "aliases" -> "target_id,0,alias_name,sort_order";
                case "external_links" -> "target_id,0,url,sort_order";
                default -> "work_id,series_id,'',0";
            };
            String where = isSeries ? "work_type=:type AND work_id" : "target_type=:type AND target_id";
            new NamedParameterJdbcTemplate(jdbc).query("SELECT " + columns + " FROM " + TABLES.get(sheet)
                    + " WHERE " + where + " IN (:works)", Map.of("type", isSeries ? table : type, "works", works), rs -> {
                long work = rs.getLong(1), ref = rs.getLong(2);
                existing.add(new Key(work, sheet, ref, rs.getString(3)));
                last.merge(new Group(work, sheet), rs.getLong(4), Math::max);
                if (isSeries) series.merge(work, ref, (a, b) -> a.equals(b) ? a : 0L);
            });
        }
    }

    Plan plan(List<ImportRow> rows, Problems problems) {
        load(table, rows.stream().<JsonNode>map(ImportRow::data).toList(), "sourceId", "name");
        Map<String, Long> works = new LinkedHashMap<>();
        Set<Long> unique = new HashSet<>();
        Map<String, List<JsonNode>> items = new HashMap<>();
        for (var row : rows) {
            try {
                long id = match(table, row.data(), "sourceId", "name");
                if (!unique.add(id)) throw new BusinessException("同一作品不能使用多个编号");
                works.put(row.rowKey(), id);
                row.data().put("name", names.get(table).get(id));
                for (var item : row.data().path("entries"))
                    items.computeIfAbsent(item.path("sheet").asText(), key -> new ArrayList<>()).add(item);
            } catch (BusinessException e) {
                problems.error(new Issue("works", row.row(), row.data().has("sourceId") ? "sourceId" : "name", row.rowKey(), e.getMessage()));
            }
        }
        items.forEach((sheet, list) -> {
            String catalog = CATALOGS.get(sheet);
            if (catalog != null) load(catalog, list, catalog + "Id", catalog + "Name");
        });
        relations(works.values());
        List<Change> changes = new ArrayList<>();
        long skipped = 0;
        for (var row : rows) {
            Long work = works.get(row.rowKey());
            if (work == null) continue;
            for (var item : row.data().path("entries")) {
                String sheet = item.path("sheet").asText();
                String catalog = CATALOGS.get(sheet);
                String field = catalog == null ? (sheet.equals("aliases") ? "aliasName" : "url")
                        : catalog + (item.has(catalog + "Id") ? "Id" : "Name");
                try {
                    long ref = catalog == null ? 0 : match(catalog, item, catalog + "Id", catalog + "Name");
                    String value = catalog == null ? item.path(field).asText("").trim() : names.get(catalog).get(ref);
                    if (value.isBlank()) throw new BusinessException("关联内容不能为空");
                    String role = item.path("role").asText("").trim();
                    if (sheet.equals("persons")) {
                        field = "role";
                        if (role.isBlank()) throw new BusinessException("人物职责不能为空");
                    }
                    if (sheet.equals("external_links")) {
                        role = item.path("title").asText("").trim();
                        if (type.equals("ANIME") && role.isBlank()) {
                            field = "title";
                            throw new BusinessException("动画外链标题不能为空");
                        }
                        if (type.equals("BOOK")) BookServiceImpl.validateLinkUrl(value);
                    }
                    if (sheet.equals("series") && series.getOrDefault(work, ref) != ref)
                        throw new BusinessException("作品已关联其他系列，不能换绑");
                    String identity = catalog == null ? value : sheet.equals("persons") ? role : "";
                    if (!existing.add(new Key(work, sheet, ref, identity))) {
                        skipped++;
                        continue;
                    }
                    field = "sortOrder";
                    var group = new Group(work, sheet);
                    long order = item.path(field).asLong(last.getOrDefault(group, -1L) + 1);
                    if (order > Integer.MAX_VALUE || (sheet.equals("persons") && order < 0))
                        throw new BusinessException("排序值超出允许范围");
                    last.merge(group, order, Math::max);
                    String prefix = switch (sheet) {
                        case "persons" -> "人物"; case "companies" -> "公司"; case "tags" -> "标签";
                        case "series" -> "系列"; case "aliases" -> "别名"; default -> "外链";
                    };
                    changes.add(new Change(row.rowKey(), work, sheet, ref, value, role, order,
                            prefix + "：" + value + (role.isEmpty() ? "" : "（" + role + "）")));
                } catch (BusinessException e) {
                    problems.error(new Issue(sheet.equals("series") ? "works" : sheet, item.path("_row").asLong(),
                            field, row.rowKey(), e.getMessage()));
                }
            }
        }
        return new Plan(works, changes, skipped, pending);
    }

    /** 只批量插入差异行，不走作品整体编辑的删除重建逻辑。 */
    void insert(Plan plan, Map<Long, Long> resolved) {
        for (var sheet : selected) {
            List<Object[]> args = new ArrayList<>();
            for (var item : plan.changes()) {
                if (!sheet.equals(item.sheet())) continue;
                long ref = resolved.getOrDefault(item.ref(), item.ref());
                args.add(switch (sheet) {
                    case "series" -> new Object[]{table, item.work(), ref};
                    case "tags" -> new Object[]{type, item.work(), ref};
                    case "aliases" -> new Object[]{type, item.work(), item.value(), item.order()};
                    case "external_links" -> new Object[]{type, item.work(), item.value(), item.role(), item.order()};
                    default -> new Object[]{type, item.work(), ref, item.role().isEmpty() ? null : item.role(), item.order()};
                });
            }
            if (args.isEmpty()) continue;
            String columns = switch (sheet) {
                case "series" -> "(work_type,work_id,series_id) VALUES (?,?,?)";
                case "tags" -> "(target_type,target_id,tag_id) VALUES (?,?,?)";
                case "aliases" -> "(target_type,target_id,alias_name,sort_order) VALUES (?,?,?,?)";
                case "external_links" -> "(target_type,target_id,url,title,sort_order) VALUES (?,?,?,?,?)";
                default -> "(target_type,target_id," + CATALOGS.get(sheet) + "_id,role,sort_order) VALUES (?,?,?,?,?)";
            };
            jdbc.batchUpdate("INSERT INTO " + TABLES.get(sheet) + columns, args);
        }
    }
}
