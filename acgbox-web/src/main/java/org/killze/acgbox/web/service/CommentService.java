package org.killze.acgbox.web.service;

import org.killze.acgbox.vo.web.AdminCommentVO;
import org.killze.acgbox.vo.web.CommentLikeVO;
import org.killze.acgbox.vo.web.CommentPageVO;
import org.killze.acgbox.vo.web.WebCommentVO;

/** 公开站作品评论，供游客、登录用户和管理端共用。 */
public interface CommentService {

    /** 公开和管理端列表每页固定 20 条。 */
    int PAGE_SIZE = 20;

    CommentPageVO<WebCommentVO> publicComments(CatalogTarget target, int page);

    CommentPageVO<WebCommentVO> publicComments(CatalogTarget target, int page, Long viewerId);

    WebCommentVO create(long authorId, CatalogTarget target, String content);

    void deleteOwn(long authorId, long commentId);

    CommentLikeVO setLike(long userId, long commentId, boolean liked);

    CommentPageVO<AdminCommentVO> adminComments(int page, String targetType, String targetName, String visibility);

    void hide(long commentId);
}
