package org.killze.acgbox.vo.web;

/** 本人对单个作品的收藏状态与评分；未收藏时两项都为 null。 */
public record WebCollectionVO(String status, Integer rating) { }
