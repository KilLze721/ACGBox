package org.killze.acgbox.vo.web;

/** 私密收藏列表只返回可见性，不返回条目、总数或统计。 */
public record WebCollectionPrivateVO(boolean visible) implements WebCollectionListVO { }
