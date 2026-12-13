package org.killze.acgbox.web.controller;

import org.killze.acgbox.vo.web.SearchRebuildVO;
import org.killze.acgbox.web.service.SearchIndexService;
import org.killze.acgbox.result.Result;
import org.springframework.web.bind.annotation.*;

/** 沿用管理端安全链，仅管理员和编辑可操作配置指定的作品索引。 */
@RestController
@RequestMapping("/search-index/rebuild")
public class SearchIndexController {
    private final SearchIndexService service;

    public SearchIndexController(SearchIndexService service) {
        this.service = service;
    }

    /** 启动重建，不接收客户端提供的索引名。 */
    @PostMapping
    public Result<SearchRebuildVO> rebuild() {
        return Result.success(service.rebuild());
    }

    /** 查询重建进度。 */
    @GetMapping("/status")
    public Result<SearchRebuildVO> status() {
        return Result.success(service.status());
    }
}
