package org.killze.acgbox.vo.content;

/** 管理端重建进度；分类计数只包含搜索服务已确认写入的作品。 */
public record SearchRebuildVO(String taskId, String status, String stage, long total, long processed,
                              long animeCount, long bookCount, String errorMessage) {
}
