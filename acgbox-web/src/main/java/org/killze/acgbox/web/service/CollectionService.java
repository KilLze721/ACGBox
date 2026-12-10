package org.killze.acgbox.web.service;

import org.killze.acgbox.vo.web.WebCollectionVO;
import org.killze.acgbox.vo.web.WebRatingSummaryVO;

/** 公开站本人收藏、个人评分与社区评分聚合。 */
public interface CollectionService {

    WebCollectionVO get(Long userId, CatalogTarget target);

    WebCollectionVO saveStatus(Long userId, CatalogTarget target, String status);

    WebCollectionVO saveRating(Long userId, CatalogTarget target, Integer rating);

    WebCollectionVO save(Long userId, CatalogTarget target, String status, Integer rating);

    WebRatingSummaryVO ratingSummary(CatalogTarget target);
}
