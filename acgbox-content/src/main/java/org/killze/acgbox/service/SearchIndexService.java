package org.killze.acgbox.service;

import org.killze.acgbox.vo.content.SearchRebuildVO;
import org.killze.acgbox.vo.content.SearchIndexStatsVO;

/** 管理端搜索索引重建与统计。 */
public interface SearchIndexService {
    /** 读取当前数量，不使用历史重建进度。 */
    SearchIndexStatsVO stats();

    /** 异步启动，已有任务时返回当前进度。 */
    SearchRebuildVO rebuild();

    /** 查询目标索引最近一次任务。 */
    SearchRebuildVO status();
}
