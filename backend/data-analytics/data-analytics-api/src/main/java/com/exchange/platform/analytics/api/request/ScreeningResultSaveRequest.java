package com.exchange.platform.analytics.api.request;

import javax.validation.constraints.NotBlank;

/**
 * 保存一次已经执行完成的筛选快照。
 *
 * <p>服务端按 queryId 读取完整缓存，仅允许调整展示排序，不接受浏览器回传当前页或尚未执行的条件。
 * 未传排序参数时沿用执行时的排序；显式空字符串表示恢复原始顺序。</p>
 */
public record ScreeningResultSaveRequest(
        @NotBlank(message = "查询结果标识不能为空") String queryId,
        String sortMetricCode,
        String sortDirection) {
    public ScreeningResultSaveRequest(String queryId) {
        this(queryId, null, null);
    }
}
