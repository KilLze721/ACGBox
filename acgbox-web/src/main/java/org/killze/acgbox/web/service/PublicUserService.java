package org.killze.acgbox.web.service;

import org.killze.acgbox.vo.web.WebCollectionListVO;
import org.killze.acgbox.vo.web.WebPublicProfileVO;

/** 公开个人主页与收藏列表。 */
public interface PublicUserService {

    /** 收藏列表固定每页 20 条，不接受客户端调整。 */
    int PAGE_SIZE = 20;

    WebPublicProfileVO profile(long userId);

    WebCollectionListVO ownCollections(long userId, int page, String targetType, String status);

    WebCollectionListVO publicCollections(long userId, int page, String targetType, String status);
}
