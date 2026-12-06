package org.killze.acgbox.web.controller;

import org.killze.acgbox.result.Result;
import org.killze.acgbox.vo.web.WebCollectionListVO;
import org.killze.acgbox.web.service.PublicUserService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

/**
 * 本人收藏列表，只按公开站 JWT 定位账号，不接收目标 userId。
 */
@RestController
@RequestMapping("/web/account/collections")
public class AccountCollectionsController {

    private final PublicUserService service;

    public AccountCollectionsController(PublicUserService service) {
        this.service = service;
    }

    /** 本人视角保留已下架作品，返回 available=false 供页面提示不可查看。 */
    @GetMapping
    public ResponseEntity<Result<WebCollectionListVO>> mine(Principal principal,
                                                            @RequestParam(required = false) String page,
                                                            @RequestParam(required = false) String targetType,
                                                            @RequestParam(required = false) String status) {
        WebCollectionListVO data = service.ownCollections(CollectionRequests.userId(principal),
                CollectionRequests.page(page), targetType, status);
        // 隐私状态随每次请求读取，禁止浏览器或代理缓存列表。
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.success(data));
    }
}
