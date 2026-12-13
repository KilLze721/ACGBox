package org.killze.acgbox.search;

import java.util.List;

/** 搜索文档与数据库主键分离，动画和书籍编号可以相同。 */
public record Document(String id, long workId, String workType, String title, List<String> aliases,
                List<String> series, List<String> persons, List<String> companies, List<String> tags,
                String description, String pinyin, String initials, List<String> titleNgram,
                String coverImageUrl, String typeName, Integer year) {}
