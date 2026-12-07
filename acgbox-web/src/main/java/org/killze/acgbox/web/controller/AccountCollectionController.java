package org.killze.acgbox.web.controller;

import org.killze.acgbox.result.Result;
import org.killze.acgbox.vo.web.WebCollectionVO;
import org.killze.acgbox.web.service.CollectionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.security.Principal;

/**
 * 本人收藏与个人评分，账号只取公开站 JWT 的 subject。
 */
@RestController
@RequestMapping("/web/account/collection")
public class AccountCollectionController {

    private final CollectionService service;

    public AccountCollectionController(CollectionService service) {
        this.service = service;
    }

    /** 读取当前账号对一部作品的收藏状态与评分，未收藏时两项为 null。 */
    @GetMapping
    public Result<WebCollectionVO> get(Principal principal,
                                       @RequestParam(required = false) String targetType,
                                       @RequestParam(required = false) String targetId) {
        return Result.success(service.get(CollectionRequests.userId(principal),
                CollectionRequests.query(targetType, targetId)));
    }

    /** 设置收藏状态；status 显式为 null 时取消收藏并删除个人评分。 */
    @PostMapping("/status")
    public Result<WebCollectionVO> saveStatus(Principal principal,
                                              @RequestBody(required = false) JsonNode json) {
        JsonNode body = CollectionRequests.body(json);
        return Result.success(service.saveStatus(CollectionRequests.userId(principal),
                CollectionRequests.target(body), CollectionRequests.status(body)));
    }

    /** 设置或清除个人评分；只更新已有收藏，不新建收藏。 */
    @PostMapping("/rating")
    public Result<WebCollectionVO> saveRating(Principal principal,
                                              @RequestBody(required = false) JsonNode json) {
        JsonNode body = CollectionRequests.body(json);
        return Result.success(service.saveRating(CollectionRequests.userId(principal),
                CollectionRequests.target(body), CollectionRequests.rating(body)));
    }

    /** 一次保存状态和评分；两者都 null 取消收藏，状态为 null 而评分非空拒绝。 */
    @PostMapping("/save")
    public Result<WebCollectionVO> save(Principal principal,
                                        @RequestBody(required = false) JsonNode json) {
        JsonNode body = CollectionRequests.body(json);
        return Result.success(service.save(CollectionRequests.userId(principal),
                CollectionRequests.target(body), CollectionRequests.status(body),
                CollectionRequests.rating(body)));
    }
}
