package org.killze.acgbox.web.controller;

import org.killze.acgbox.result.Result;
import org.killze.acgbox.vo.web.AdminCommentVO;
import org.killze.acgbox.vo.web.CommentPageVO;
import org.killze.acgbox.web.service.CommentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端评论审核：按默认可见范围分页查看，并可隐藏违规评论。
 *
 * 权限由安全配置限制为 ADMIN，控制器不接收作者或角色参数。
 */
@RestController
@RequestMapping("/admin/comments")
public class AdminCommentController {

    private final CommentService commentService;

    public AdminCommentController(CommentService commentService) {
        this.commentService = commentService;
    }

    @GetMapping
    public Result<CommentPageVO<AdminCommentVO>> list(@RequestParam(required = false) String page,
                                                      @RequestParam(required = false) String targetType,
                                                      @RequestParam(required = false) String targetName,
                                                      @RequestParam(required = false) String visibility) {
        return Result.success(commentService.adminComments(CollectionRequests.page(page),
                CommentRequests.optionalTargetType(targetType),
                CommentRequests.optionalTargetName(targetName),
                CommentRequests.visibility(visibility)));
    }

    @PostMapping("/{commentId}/hide")
    public Result<Void> hide(@PathVariable String commentId) {
        commentService.hide(CommentRequests.commentId(commentId));
        return Result.success();
    }
}
