package com.exchange.platform.research.service.support;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Component;
import com.exchange.platform.research.api.request.AssetAllocationRequest;
import com.exchange.platform.research.api.request.AssetAllocationRequest.Band;
import com.exchange.platform.analytics.api.response.InvestmentScopeView;
import com.exchange.platform.common.core.exception.BusinessException;

/** 仅检查配置结构和明显无解条件；最终选股及权重数值统一由后续构建内核检查。 */
@Component
public class AssetAllocationValidator {

    /** 校验类别、十进制区间、总和及数量/集中度的必要条件，不分配权重。 */
    public void validate(AssetAllocationRequest request, InvestmentScopeView resolved) {
        Band stock = request.stock();
        Band cash = request.cash();
        band(stock, "股票");
        band(cash, "现金");
        Set<String> types = new HashSet<>(request.assetTypes());
        if (types.size() != request.assetTypes().size()) {
            fail("资产类型不能重复");
        }
        if (stock.target().add(cash.target()).compareTo(BigDecimal.ONE) != 0) {
            fail("股票和现金目标比例合计必须为100%");
        }
        if (stock.min().add(cash.min()).compareTo(BigDecimal.ONE) > 0
                || stock.max().add(cash.max()).compareTo(BigDecimal.ONE) < 0) {
            fail("资产类别允许区间无法合计为100%");
        }
        if (cash.target().compareTo(request.minCashWeight()) < 0
                || cash.max().compareTo(request.minCashWeight()) < 0) {
            fail("现金目标或上限低于最低现金要求");
        }
        if (!types.contains("STOCK") && (stock.max().signum() != 0
                || !request.scope().sources().isEmpty() || !request.scope().excludedCodes().isEmpty())) {
            fail("未允许股票时，股票区间和范围必须为空或零");
        }
        if (!types.contains("CASH") && cash.max().signum() != 0) {
            fail("未允许现金时，现金区间必须为零");
        }
        int count = resolved.members().size();
        int maximum = Math.min(request.maxHoldings(), count);
        if (request.minHoldings() > request.maxHoldings() || request.minHoldings() > count) {
            fail("持仓数量下限超过上限或排除后的实际候选数量");
        }
        if (stock.target().signum() == 0 && request.minHoldings() > 0) {
            fail("股票目标为零时不能要求持有股票");
        }
        if (stock.max().signum() > 0 && count == 0) {
            fail("股票允许比例大于零时必须有有效非空候选范围");
        }
        if (!types.contains("STOCK") && (request.minHoldings() != 0 || request.maxHoldings() != 0)) {
            fail("仅现金配置的股票持仓数量必须为零");
        }
        BigDecimal capacity = request.maxSingleWeight().multiply(BigDecimal.valueOf(maximum));
        if (stock.target().compareTo(capacity) > 0 || stock.min().compareTo(capacity) > 0) {
            fail("单标的上限与最多持仓数量无法承载股票目标或下限");
        }
        if (stock.target().signum() > 0 && request.maxIndustryWeight().signum() == 0) {
            fail("股票目标大于零时行业上限必须大于零");
        }
        // 仅当全部来源均为明确行业时，行业数才是可证明的容量上界；其他来源不能猜行业。
        if (!resolved.sources().isEmpty()
                && resolved.sources().stream().allMatch(source -> "BOARD".equals(source.kind()))) {
            long industries = resolved.members().stream().flatMap(member -> member.sourceIndexes().stream())
                    .distinct().count();
            if (stock.target().compareTo(request.maxIndustryWeight().multiply(BigDecimal.valueOf(industries))) > 0) {
                fail("候选行业数量与行业上限无法承载股票目标");
            }
        }
    }

    /** 每个类别的目标必须在声明区间之内。 */
    private void band(Band band, String label) {
        if (band.min().compareTo(band.target()) > 0 || band.target().compareTo(band.max()) > 0) {
            fail(label + "目标必须位于允许区间内");
        }
    }

    /** 静态规则冲突使用独立业务错误码。 */
    private void fail(String message) {
        throw new BusinessException(44022, message);
    }
}
