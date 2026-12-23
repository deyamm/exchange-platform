package com.exchange.platform.research.api.response;

/** H所属收益原结果；状态变化不覆盖原输入或原金额，摘要省略JSON正文。 */
public record AccountReturnView(String id, String startDate, String endDate, String createdAt,
        String status, String diagnostic, String benchmarkCode, String resultJson, String inputJson) {
}
