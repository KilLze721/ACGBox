package org.killze.acgbox.web.controller;

import org.killze.acgbox.result.Result;
import org.killze.acgbox.vo.web.WebCollectionListVO;
import org.killze.acgbox.vo.web.WebPublicProfileVO;
import org.killze.acgbox.web.service.PublicUserService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 游客可读的个人主页与公开收藏列表，任何 Bearer 令牌都不会提升为本视角。
 */
@RestController
@RequestMapping("/web/users")
public class PublicUserController {

    private final PublicUserService service;

    public PublicUserController(PublicUserService service) {
        this.service = service;
    }

    /** 公开资料白名单，不返回邮箱、验证状态和角色。 */
    @GetMapping("/{userId}/profile")
    public ResponseEntity<Result<WebPublicProfileVO>> profile(@PathVariable String userId) {
        WebPublicProfileVO data = service.profile(CollectionRequests.publicUserId(userId));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.success(data));
    }

    /** 公开收藏列表；私密时只返回 visible=false。 */
    @GetMapping("/{userId}/collections")
    public ResponseEntity<Result<WebCollectionListVO>> collections(@PathVariable String userId,
                                                                   @RequestParam(required = false) String page,
                                                                   @RequestParam(required = false) String targetType,
                                                                   @RequestParam(required = false) String status) {
        long ownerId = CollectionRequests.publicUserId(userId);
        WebCollectionListVO data = service.publicCollections(ownerId, CollectionRequests.page(page),
                targetType, status);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.success(data));
    }
}
