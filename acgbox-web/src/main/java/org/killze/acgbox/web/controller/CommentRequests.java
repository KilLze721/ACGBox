package org.killze.acgbox.web.controller;

import org.killze.acgbox.exception.BusinessException;
import tools.jackson.databind.JsonNode;

/**
 * 评论接口的请求解析，缺字段、类型错误和非法值直接报业务错误，
 * 不把数字、对象或缺失内容隐式转换成文本。
 */
final class CommentRequests {

    private CommentRequests() { }

    /** 请求体必须包含文本 content；两端空白和长度由服务层继续校验。 */
    static String content(JsonNode body) {
        JsonNode node = body.get("content");
        if (node == null || node.isNull()) {
            throw new BusinessException("评论内容不能为空");
        }
        if (!node.isTextual()) {
            throw new BusinessException("评论内容必须为文本");
        }
        return node.asText();
    }

    /** 评论 ID 为十进制正整数，超出范围时直接报错。 */
    static long commentId(String value) {
        if (value == null || !value.matches("[0-9]+")) {
            throw new BusinessException("commentId 必须为有效的评论 ID");
        }
        try {
            long id = Long.parseLong(value);
            if (id < 1) {
                throw new BusinessException("commentId 必须为有效的评论 ID");
            }
            return id;
        } catch (NumberFormatException exception) {
            throw new BusinessException("commentId 必须为有效的评论 ID");
        }
    }

    /** 管理端可选作品类型，空值表示不筛选。 */
    static String optionalTargetType(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!"ANIME".equals(value) && !"BOOK".equals(value)) {
            throw new BusinessException("targetType 必须为 ANIME 或 BOOK");
        }
        return value;
    }

    /** 管理端可选作品 ID，空值表示不筛选。 */
    static Long optionalTargetId(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!value.matches("[0-9]+")) {
            throw new BusinessException("targetId 必须为有效的作品 ID");
        }
        try {
            long id = Long.parseLong(value);
            if (id < 1 || id > Integer.MAX_VALUE) {
                throw new BusinessException("targetId 必须为有效的作品 ID");
            }
            return id;
        } catch (NumberFormatException exception) {
            throw new BusinessException("targetId 必须为有效的作品 ID");
        }
    }

    /** 管理端可选可见性，空值由服务层按 VISIBLE 处理。 */
    static String visibility(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        if (!"VISIBLE".equals(value) && !"HIDDEN".equals(value)) {
            throw new BusinessException("visibility 必须为 VISIBLE 或 HIDDEN");
        }
        return value;
    }

    /** 点赞请求必须显式提交布尔 liked，不接受字符串或隐式取反。 */
    static boolean liked(JsonNode body) {
        JsonNode node = body.get("liked");
        if (node == null || !node.isBoolean()) {
            throw new BusinessException("liked 必须为 true 或 false");
        }
        return node.booleanValue();
    }
}
