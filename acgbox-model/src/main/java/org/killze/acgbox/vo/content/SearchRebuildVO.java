package org.killze.acgbox.vo.content;

/** 管理端重建进度；swapTaskUid 仅指交换任务，旧进度和尚未取得编号时为空，0 也是有效编号。 */
public record SearchRebuildVO(String taskId, String status, String stage, long total, long processed,
                              long animeCount, long bookCount, String errorMessage, Long swapTaskUid) {
}
