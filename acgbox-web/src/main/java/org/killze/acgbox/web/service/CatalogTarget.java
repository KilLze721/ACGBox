package org.killze.acgbox.web.service;

import org.killze.acgbox.exception.BusinessException;

/**
 * 已校验的公开作品定位：类型只允许 ANIME、BOOK，ID 范围与公开详情一致。
 */
public record CatalogTarget(String type, long id) {

    /**
     * 校验作品类型和 ID，不接受小写类型、非正整数或超出公开详情范围的 ID。
     *
     * @param type 作品类型
     * @param id 作品 ID
     * @return 已校验的作品定位
     */
    public static CatalogTarget of(String type, long id) {
        if (!"ANIME".equals(type) && !"BOOK".equals(type)) {
            throw new BusinessException("targetType 必须为 ANIME 或 BOOK");
        }
        if (id < 1 || id > Integer.MAX_VALUE) {
            throw new BusinessException("targetId 必须为有效的作品 ID");
        }
        return new CatalogTarget(type, id);
    }

    /** 是否查询动画表，书籍使用同一套字段和公开条件。 */
    public boolean anime() {
        return "ANIME".equals(type);
    }
}
