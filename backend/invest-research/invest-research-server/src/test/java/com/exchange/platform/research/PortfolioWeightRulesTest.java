package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.research.api.response.PortfolioDraftView;
import com.exchange.platform.research.service.support.PortfolioWeightRules;

/** 以精确Decimal值验证P域权重单位、校验和尾差分配。 */
class PortfolioWeightRulesTest {
    private final PortfolioWeightRules rules = new PortfolioWeightRules();

    @Test
    void preservesPrecisionAndRejectsInvalidWeight() {
        assertThat(rules.validateWeight(new BigDecimal("12.123456789012")))
            .isEqualByComparingTo("12.123456789012");
        assertThatThrownBy(() -> rules.validateWeight(new BigDecimal("100.000000000001")))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> rules.validateWeight(new BigDecimal("-0.01")))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void equalWeightsAssignTailToLastMemberDeterministically() {
        List<BigDecimal> first = rules.equalWeights(3);
        assertThat(first).containsExactly(new BigDecimal("33.333333333333"),
            new BigDecimal("33.333333333333"), new BigDecimal("33.333333333334"));
        assertThat(first.stream().reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("100");
        assertThat(rules.equalWeights(3)).isEqualTo(first);
    }

    @Test
    void stockCashIsRemainderAndIndexDraftNeedsFullAllocation() {
        List<PortfolioDraftView.Member> members = List.of(
            new PortfolioDraftView.Member(MarketAssetType.STOCK, "600000.SH", "浦发银行", "50.000000000000", 0),
            new PortfolioDraftView.Member(MarketAssetType.STOCK, "000001.SZ", "平安银行", "20.000000000000", 1));
        var stock = rules.evaluate(1, members, MarketAssetType.STOCK);
        assertThat(stock.cashWeightPercent()).isEqualTo("30.000000000000");
        var index = rules.evaluate(1, List.of(new PortfolioDraftView.Member(
            MarketAssetType.INDEX, "000300.SH", "沪深300", "70.000000000000", 0)), MarketAssetType.INDEX);
        assertThat(index.cashWeightPercent()).isNull();
        assertThat(index.validForSubmission()).isFalse();
    }
}
