package com.exchange.platform.research.service.support;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.api.response.PortfolioAssetCapabilityView;

/** 本期组合资产能力；G2可直接复用分类及校验，不扩建策略/账户矩阵。 */
@Component
public class PortfolioAssetPolicy {

    /** 先判属性混类，再判本期支持，空集合仍为未知属性。 */
    public List<MarketAssetType> validate(Collection<MarketAssetType> input) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        if (input.contains(null)) {
            throw new BusinessException(40001, "资产类别不能为空值");
        }
        Set<MarketAssetType> types = EnumSet.copyOf(input);
        if (types.contains(MarketAssetType.INDEX) && types.size() > 1) {
            throw new BusinessException(40001, "不可同时选择可交易标的和指标类标的");
        }
        if (types.stream().anyMatch(type -> !supported(type))) {
            throw new BusinessException(40001, "本期组合仅支持股票和指数");
        }
        if (types.size() != input.size()) {
            throw new BusinessException(40001, "资产类别不能重复");
        }
        return List.copyOf(types);
    }

    /** 所有枚举都有属性，只有已交付的类型才声明组合可用。 */
    public List<PortfolioAssetCapabilityView> capabilities() {
        return Arrays.stream(MarketAssetType.values()).map(type -> new PortfolioAssetCapabilityView(
            type, type.getDisplayName(), property(type), supported(type),
            supported(type) ? null : "本期组合尚不支持该类别")).toList();
    }

    /** 未限定类别且无成员时不推断计算属性。 */
    public String calculationProperty(List<MarketAssetType> types) {
        return types.isEmpty() ? null : property(types.get(0));
    }

    /** 指数为指标属性，其余已有枚举为可交易属性。 */
    private String property(MarketAssetType type) {
        return type == MarketAssetType.INDEX ? "INDICATOR" : "TRADABLE";
    }

    /** 当前组合能力与公共枚举本身的存在性分开。 */
    private boolean supported(MarketAssetType type) {
        return type == MarketAssetType.STOCK || type == MarketAssetType.INDEX;
    }
}
