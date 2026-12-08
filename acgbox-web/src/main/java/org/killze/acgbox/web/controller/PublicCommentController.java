package org.killze.acgbox.web.controller;

import org.killze.acgbox.result.Result;
import org.killze.acgbox.vo.web.CommentPageVO;
import org.killze.acgbox.vo.web.WebCommentVO;
import org.killze.acgbox.web.service.CatalogTarget;
import org.killze.acgbox.web.service.CommentService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

/**
 * 公开作品评论读取。
 *
 * 游客可读；携带公开站 JWT 时解析当前账号，仅用于返回 likedByMe，公开内容和排序不变。
 */
@RestController
@RequestMapping("/web/catalog/comments")
public class PublicCommentController {

    private final CommentService commentService;

    public PublicCommentController(CommentService commentService) {
        this.commentService = commentService;
    }

    @GetMapping
    public ResponseEntity<Result<CommentPageVO<WebCommentVO>>> list(
            Principal principal,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String page) {
        CatalogTarget target = CollectionRequests.query(targetType, targetId);
        CommentPageVO<WebCommentVO> result = commentService.publicComments(target,
                CollectionRequests.page(page), CollectionRequests.optionalUserId(principal));
        // 登录后包含个人点赞状态，评论也可能被隐藏或删除，禁止客户端缓存。
        return ResponseEntity.ok()
                .header(HttpHeaders.VARY, HttpHeaders.AUTHORIZATION)
                .cacheControl(CacheControl.noStore())
                .body(Result.success(result));
    }
}
