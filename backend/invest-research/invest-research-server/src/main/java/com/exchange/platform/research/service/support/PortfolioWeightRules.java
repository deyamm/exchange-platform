package com.exchange.platform.research.service.support;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.research.api.response.PortfolioDraftView;

/** P域精确百分数校验与稳定等权尾差分配。 */
@Component
public class PortfolioWeightRules {
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final int SCALE = 12;

    /** 拒绝负数、超界及超精度输入，不对非法权重自动归一。 */
    public BigDecimal validateWeight(BigDecimal value) {
        if (value == null || value.signum() < 0 || value.compareTo(HUNDRED) > 0
                || value.stripTrailingZeros().scale() > SCALE) {
            throw new IllegalArgumentException("权重须为0至100之间且最多12位小数的百分数");
        }
        return value.setScale(SCALE, RoundingMode.UNNECESSARY);
    }

    /** 返回按成员顺序分配的等权百分数，最后一项吸收精确尾差。 */
    public List<BigDecimal> equalWeights(int memberCount) {
        if (memberCount < 1) {
            throw new IllegalArgumentException("至少选择一个成员才能执行等权分配");
        }
        BigDecimal each = HUNDRED.divide(BigDecimal.valueOf(memberCount), SCALE, RoundingMode.DOWN);
        List<BigDecimal> result = new ArrayList<>(memberCount);
        BigDecimal allocated = BigDecimal.ZERO.setScale(SCALE);
        for (int index = 0; index < memberCount; index++) {
            BigDecimal weight = index == memberCount - 1 ? HUNDRED.subtract(allocated) : each;
            result.add(weight);
            allocated = allocated.add(weight);
        }
        return List.copyOf(result);
    }

    /** 草稿可不完整保存；指数只有恰好100%才满足提交前校验。 */
    public PortfolioDraftView evaluate(long version, List<PortfolioDraftView.Member> members,
            MarketAssetType portfolioType) {
        BigDecimal total = members.stream().map(member -> new BigDecimal(member.weightPercent()))
            .reduce(BigDecimal.ZERO.setScale(SCALE), BigDecimal::add);
        List<String> errors = new ArrayList<>();
        if (members.isEmpty() && portfolioType == null) {
            errors.add("无成员且资产类别未确定，不能发布");
        }
        if (total.compareTo(HUNDRED) > 0) {
            errors.add("标的权重合计不能超过100%");
        }
        // 指数组合没有现金剩余；用null区别于股票组合的0%现金，避免把未满100%误示为现金。
        BigDecimal cash = portfolioType == MarketAssetType.STOCK ? HUNDRED.subtract(total) : null;
        if (portfolioType == MarketAssetType.INDEX && total.compareTo(HUNDRED) != 0) {
            errors.add("指数组合提交前标的权重合计必须为100%");
        }
        return new PortfolioDraftView(version, members, total.toPlainString(), cash == null ? null : cash.toPlainString(),
            errors.isEmpty(), List.copyOf(errors));
    }
}
