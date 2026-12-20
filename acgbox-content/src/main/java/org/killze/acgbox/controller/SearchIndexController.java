package org.killze.acgbox.controller;

import org.killze.acgbox.vo.content.SearchRebuildVO;
import org.killze.acgbox.vo.content.SearchIndexStatsVO;
import org.killze.acgbox.service.SearchIndexService;
import org.killze.acgbox.result.Result;
import org.springframework.web.bind.annotation.*;

/** 沿用管理端安全链，仅管理员和编辑可操作配置指定的作品索引。 */
@RestController
@RequestMapping("/search-index")
public class SearchIndexController {
    private final SearchIndexService service;

    public SearchIndexController(SearchIndexService service) {
        this.service = service;
    }

    /** 启动重建，不接收客户端提供的索引名。 */
    @PostMapping("/rebuild")
    public Result<SearchRebuildVO> rebuild() {
        return Result.success(service.rebuild());
    }

    /** 查询重建进度。 */
    @GetMapping("/rebuild/status")
    public Result<SearchRebuildVO> status() {
        return Result.success(service.status());
    }

    /** 当前数量独立读取，不影响重建进度轮询。 */
    @GetMapping("/stats")
    public Result<SearchIndexStatsVO> stats() {
        return Result.success(service.stats());
    }
}
