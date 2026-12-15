package org.killze.acgbox.service.impl;

import net.sourceforge.pinyin4j.PinyinHelper;
import org.killze.acgbox.search.Document;
import org.killze.acgbox.mapper.SearchIndexMapper;
import org.springframework.stereotype.Component;

import java.util.*;

/** 每批按作品归组名称；保留顺序并合并同名或多职责关系。 */
@Component
class SearchDocuments {
    private final SearchIndexMapper mapper;

    SearchDocuments(SearchIndexMapper mapper) {
        this.mapper = mapper;
    }

    long total() {
        return mapper.countPublic(true) + mapper.countPublic(false);
    }

    /** 关联查询只接收本批已公开的作品编号。 */
    List<Document> batch(boolean anime, long after) {
        return assemble(anime, mapper.selectBatch(anime, after));
    }

    /** 增量重读数据库当前值，和全量使用同一套关联、拼音及分词规则。 */
    List<Document> changed(boolean anime, List<Long> ids) {
        return ids.isEmpty() ? List.of() : assemble(anime, mapper.selectChanged(anime, ids));
    }

    private List<Document> assemble(boolean anime, List<SearchIndexMapper.Work> works) {
        if (works.isEmpty()) {
            return List.of();
        }
        String type = anime ? "ANIME" : "BOOK";
        var ids = works.stream().map(SearchIndexMapper.Work::id).toList();
        Map<Long, Names> names = new HashMap<>();
        ids.forEach(id -> names.put(id, new Names()));
        mapper.selectNames(anime, ids).forEach(n -> names.get(n.workId()).add(n.kind(), n.name()));
        mapper.selectPersons(type, ids).forEach(n -> names.get(n.workId()).add("persons", n.name()));
        mapper.selectCompanies(type, ids).forEach(n -> names.get(n.workId()).add("companies", n.name()));
        return works.stream().map(w -> document(w, anime ? "anime" : "book", names.get(w.id()))).toList();
    }

    /** 中文采用首个无声调读音，保留拉丁字母和数字；按码点生成相邻双字。 */
    private Document document(SearchIndexMapper.Work work, String type, Names names) {
        StringBuilder full = new StringBuilder();
        StringBuilder initials = new StringBuilder();
        Set<String> grams = new LinkedHashSet<>();
        String previous = "";
        for (int cp : work.title().codePoints().toArray()) {
            if (!Character.isLetterOrDigit(cp)) {
                previous = "";
                continue;
            }
            String current = Character.toString(cp);
            if (!previous.isEmpty()) {
                grams.add(previous + current);
            }
            previous = current;
            String[] readings = Character.isBmpCodePoint(cp) ? PinyinHelper.toHanyuPinyinStringArray((char) cp) : null;
            String part = readings == null || readings.length == 0 ? current.toLowerCase(Locale.ROOT)
                    : readings[0].replaceAll("[0-5]$", "").replace("u:", "v");
            full.append(part);
            initials.appendCodePoint(part.codePointAt(0));
        }
        return new Document(type + "_" + work.id(), work.id(), type, work.title(),
                names.list("aliases"), names.list("series"), names.list("persons"), names.list("companies"),
                names.list("tags"), work.description(), full.toString(), initials.toString(), List.copyOf(grams),
                work.coverImageUrl(), work.typeName(), work.workDate() == null ? null : work.workDate().getYear());
    }

    private static class Names {
        private final Map<String, Set<String>> values = new HashMap<>();

        void add(String kind, String name) {
            if (name != null && !name.isBlank()) {
                values.computeIfAbsent(kind, key -> new LinkedHashSet<>()).add(name.strip());
            }
        }

        List<String> list(String kind) {
            return List.copyOf(values.getOrDefault(kind, Set.of()));
        }
    }
}
