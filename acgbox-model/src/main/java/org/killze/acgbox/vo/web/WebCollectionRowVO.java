package org.killze.acgbox.vo.web;

import java.time.LocalDateTime;

/**
 * 收藏列表条目：available 为 false 表示作品已隐藏或不存在，
 * 此时 name、coverUrl 为 null，由页面显示“作品暂不可查看”。
 */
public record WebCollectionRowVO(String targetType, Long targetId, String name, String coverUrl,
                                 String status, Integer rating, LocalDateTime createdAt, boolean available) { }
