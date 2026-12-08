package org.killze.acgbox.web.controller;

import org.killze.acgbox.exception.BusinessException;
import org.killze.acgbox.web.service.CatalogTarget;
import tools.jackson.databind.JsonNode;

import java.security.Principal;
import java.util.Set;

/**
 * 收藏与评分接口的请求解析，缺字段、类型错误和非法值都直接报业务错误，
 * 不把 0、小数、字符串或缺失字段隐式转换成 null 或整数。
 */
final class CollectionRequests {

    private static final Set<String> STATUSES = Set.of("WANT", "DOING", "DONE", "ON_HOLD", "DROPPED");

    private CollectionRequests() { }

    /** 解析查询参数中的 targetType 和 targetId。 */
    static CatalogTarget query(String targetType, String targetId) {
        return CatalogTarget.of(targetType, parseWorkId(targetId));
    }

    /** 请求体必须为 JSON 对象。 */
    static JsonNode body(JsonNode json) {
        if (json == null || !json.isObject()) {
            throw new BusinessException("请求体必须为 JSON 对象");
        }
        return json;
    }

    /** 从请求体读取 JSON 形式的 targetType 和整数 targetId。 */
    static CatalogTarget target(JsonNode body) {
        JsonNode type = body.get("targetType");
        JsonNode id = body.get("targetId");
        if (type == null || !type.isTextual()) {
            throw new BusinessException("targetType 必须为 ANIME 或 BOOK");
        }
        if (id == null || !id.isIntegralNumber() || !id.canConvertToLong()) {
            throw new BusinessException("targetId 必须为有效的作品 ID");
        }
        return CatalogTarget.of(type.asText(), id.longValue());
    }

    /** status 字段必须显式存在，null 表示取消收藏。 */
    static String status(JsonNode body) {
        if (!body.has("status")) {
            throw new BusinessException("status 字段必须提供，取消收藏请传 null");
        }
        JsonNode node = body.get("status");
        if (node.isNull()) {
            return null;
        }
        if (!node.isTextual() || !STATUSES.contains(node.asText())) {
            throw new BusinessException("status 必须为 WANT、DOING、DONE、ON_HOLD 或 DROPPED");
        }
        return node.asText();
    }

    /** rating 字段必须显式存在，null 表示清除评分；只接受 1 到 10 的整数。 */
    static Integer rating(JsonNode body) {
        if (!body.has("rating")) {
            throw new BusinessException("rating 字段必须提供，清除评分请传 null");
        }
        JsonNode node = body.get("rating");
        if (node.isNull()) {
            return null;
        }
        if (!node.isIntegralNumber() || !node.canConvertToInt()
                || node.intValue() < 1 || node.intValue() > 10) {
            throw new BusinessException("rating 必须为 1 到 10 的整数");
        }
        return node.intValue();
    }

    /** 公开站认证链已校验账号状态和令牌版本，这里只取令牌 subject。 */
    static long userId(Principal principal) {
        if (principal == null) {
            throw new BusinessException("登录状态无效，请重新登录");
        }
        try {
            return Long.parseLong(principal.getName());
        } catch (NumberFormatException exception) {
            throw new BusinessException("登录状态无效，请重新登录");
        }
    }

    /** 公开读取接口允许游客，登录时才返回账号 ID。 */
    static Long optionalUserId(Principal principal) {
        return principal == null ? null : userId(principal);
    }

    /** 收藏列表页码从 1 开始，省略时按 1 处理，不接受小数或非数字。 */
    static int page(String value) {
        if (value == null || value.isBlank()) {
            return 1;
        }
        if (!value.matches("[0-9]+")) {
            throw new BusinessException("page 必须为大于等于 1 的整数");
        }
        try {
            int page = Integer.parseInt(value);
            if (page < 1) {
                throw new BusinessException("page 必须为大于等于 1 的整数");
            }
            return page;
        } catch (NumberFormatException exception) {
            throw new BusinessException("page 必须为大于等于 1 的整数");
        }
    }

    /** 公开个人主页路径中的账号 ID，只接受正的十进制整数。 */
    static long publicUserId(String value) {
        if (value == null || !value.matches("[0-9]+")) {
            throw new BusinessException("userId 必须为有效的用户 ID");
        }
        try {
            long userId = Long.parseLong(value);
            if (userId < 1) {
                throw new BusinessException("userId 必须为有效的用户 ID");
            }
            return userId;
        } catch (NumberFormatException exception) {
            throw new BusinessException("userId 必须为有效的用户 ID");
        }
    }

    private static long parseWorkId(String targetId) {
        if (targetId == null || !targetId.matches("[0-9]+")) {
            throw new BusinessException("targetId 必须为有效的作品 ID");
        }
        try {
            return Long.parseLong(targetId);
        } catch (NumberFormatException exception) {
            throw new BusinessException("targetId 必须为有效的作品 ID");
        }
    }
}
