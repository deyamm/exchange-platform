package com.exchange.platform.analytics.api.response;

import java.time.LocalDateTime;
import java.util.List;
import com.exchange.platform.analytics.api.request.InvestmentScopeSource;

/** 一次完整当前范围读取证据，不代表历史有效成员或最终持仓。 */
public record InvestmentScopeView(
        LocalDateTime resolvedAt,
        List<InvestmentScopeSource> sources,
        List<Member> members,
        List<Member> excludedMembers) {

    /** 发布股票身份和所有来源序号；序号对应sources，联合去重不丢失来源。 */
    public record Member(String targetType, String targetCode, String targetName, List<Integer> sourceIndexes) {
    }
}
