package org.killze.acgbox.vo.web;

import java.util.List;

/** 可见收藏列表，固定每页 20 条；私密时使用 {@link WebCollectionPrivateVO}。 */
public record WebCollectionPageVO(boolean visible, List<WebCollectionRowVO> rows, long total,
                                  int page, int pageSize, int totalPages) implements WebCollectionListVO { }
