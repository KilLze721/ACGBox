package org.killze.acgbox.web.controller;

import org.killze.acgbox.result.Result;
import org.killze.acgbox.vo.web.WebRatingSummaryVO;
import org.killze.acgbox.web.service.CollectionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 游客可读的社区评分聚合，返回平均分、人数和 1 到 10 分分布。
 */
@RestController
@RequestMapping("/web/catalog/rating-summary")
public class CatalogRatingController {

    private final CollectionService service;

    public CatalogRatingController(CollectionService service) {
        this.service = service;
    }

    /** 只返回聚合值，不返回任何账号、单条评分或管理端个人评分。 */
    @GetMapping
    public Result<WebRatingSummaryVO> summary(@RequestParam(required = false) String targetType,
                                              @RequestParam(required = false) String targetId) {
        return Result.success(service.ratingSummary(CollectionRequests.query(targetType, targetId)));
    }
}
