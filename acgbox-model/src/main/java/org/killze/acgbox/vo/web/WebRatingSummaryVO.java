package org.killze.acgbox.vo.web;

import java.math.BigDecimal;
import java.util.List;

/**
 * 社区评分聚合：average 保留一位小数，没有评分时为 null；
 * distribution 固定按 1 到 10 分排列，共十个非负计数。
 */
public record WebRatingSummaryVO(BigDecimal average, long count, List<Long> distribution) { }
