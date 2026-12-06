package org.killze.acgbox.vo.web;

/** 收藏列表响应，公开列表不可见时只携带 visible=false。 */
public sealed interface WebCollectionListVO permits WebCollectionPageVO, WebCollectionPrivateVO { }
