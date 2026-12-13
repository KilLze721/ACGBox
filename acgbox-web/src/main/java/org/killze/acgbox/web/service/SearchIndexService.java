package org.killze.acgbox.web.service;

import org.killze.acgbox.vo.web.SearchRebuildVO;

/** 管理端搜索索引全量重建。 */
public interface SearchIndexService {
    /** 异步启动，已有任务时返回当前进度。 */
    SearchRebuildVO rebuild();

    /** 查询目标索引最近一次任务。 */
    SearchRebuildVO status();
}
