package org.killze.acgbox.vo.content;

/** 当前正式索引文档数与数据库公开作品数；无法读取索引时前者为 null。 */
public record SearchIndexStatsVO(Long indexedCount, long publicCount) { }
