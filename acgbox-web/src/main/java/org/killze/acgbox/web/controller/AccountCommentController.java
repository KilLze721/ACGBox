package org.killze.acgbox.web.controller;

import org.killze.acgbox.result.Result;
import org.killze.acgbox.vo.web.CommentLikeVO;
import org.killze.acgbox.vo.web.WebCommentVO;
import org.killze.acgbox.web.service.CatalogTarget;
import org.killze.acgbox.web.service.CommentService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.security.Principal;

/**
 * 公开站账号评论写入：发布、删除本人评论和点赞。
 *
 * 当前账号只从公开站 JWT 识别，不接受请求中的作者 ID。
 */
@RestController
@RequestMapping("/web/account/comments")
public class AccountCommentController {

    private final CommentService commentService;

    public AccountCommentController(CommentService commentService) {
        this.commentService = commentService;
    }

    @PostMapping
    public Result<WebCommentVO> create(Principal principal,
                                       @RequestBody(required = false) JsonNode body) {
        JsonNode json = CollectionRequests.body(body);
        CatalogTarget target = CollectionRequests.target(json);
        String content = CommentRequests.content(json);
        long userId = CollectionRequests.userId(principal);
        return Result.success(commentService.create(userId, target, content));
    }

    @DeleteMapping("/{commentId}")
    public Result<Void> delete(Principal principal, @PathVariable String commentId) {
        long userId = CollectionRequests.userId(principal);
        commentService.deleteOwn(userId, CommentRequests.commentId(commentId));
        return Result.success();
    }

    /** 明确点赞或取消点赞，成功返回数据库总数和当前账号的最新状态。 */
    @PutMapping("/{commentId}/like")
    public Result<CommentLikeVO> like(Principal principal, @PathVariable String commentId,
                                      @RequestBody(required = false) JsonNode body) {
        JsonNode json = CollectionRequests.body(body);
        long userId = CollectionRequests.userId(principal);
        long id = CommentRequests.commentId(commentId);
        return Result.success(commentService.setLike(userId, id, CommentRequests.liked(json)));
    }
}
