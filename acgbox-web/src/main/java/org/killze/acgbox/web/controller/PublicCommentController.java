package org.killze.acgbox.web.controller;

import org.killze.acgbox.result.Result;
import org.killze.acgbox.vo.web.CommentPageVO;
import org.killze.acgbox.vo.web.WebCommentVO;
import org.killze.acgbox.web.service.CatalogTarget;
import org.killze.acgbox.web.service.CommentService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公开作品评论读取。
 *
 * 该路径在公开匿名链中，即使请求携带令牌也不会解析，始终只返回公开可见评论。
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
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String targetId,
            @RequestParam(required = false) String page) {
        CatalogTarget target = CollectionRequests.query(targetType, targetId);
        CommentPageVO<WebCommentVO> result = commentService.publicComments(target,
                CollectionRequests.page(page));
        // 评论可能被隐藏或删除，禁止客户端缓存上一次公开列表。
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.success(result));
    }
}
