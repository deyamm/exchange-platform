package com.exchange.platform.research.api.response;

/** H日常/受控历史查询模型；金额和份额均为精确文本。 */
public record AccountView(String id, String code, String name, String description,
        String accountType, String managementMode, String status, String currency,
        String initialCash, String cash, String available, String frozen, String shares,
        int segment, String valuationKind, String securitiesDiagnostic, long version, Benchmark benchmark, String businessTime) {
    /** 经A唯一已发布指数身份核验后的可选基准。 */
    public record Benchmark(String targetType, String targetCode, String targetName) {
    }
}
