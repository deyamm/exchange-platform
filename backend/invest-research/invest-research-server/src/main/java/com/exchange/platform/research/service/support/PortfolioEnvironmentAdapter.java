package com.exchange.platform.research.service.support;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.entity.Portfolio;
import com.exchange.platform.research.entity.PortfolioConfiguration;
import com.exchange.platform.research.entity.PortfolioStrategyBinding;
import com.exchange.platform.research.entity.StrategyInstance;
import com.exchange.platform.research.mapper.PortfolioConfigurationMapper;
import com.exchange.platform.research.mapper.PortfolioMapper;
import com.exchange.platform.research.mapper.PortfolioStrategyBindingMapper;
import com.fasterxml.jackson.databind.JsonNode;

/** Production independent P adapter; no H/B objects, client positions or copied S state. */
@Component
@ConditionalOnProperty(name = "portfolio.strategy.adapter-enabled", havingValue = "true", matchIfMissing = true)
public class PortfolioEnvironmentAdapter implements StrategyEnvironmentAdapter {
    private final PortfolioStrategyStateReader state;
    private final PortfolioStrategyBindingMapper bindings;
    private final PortfolioMapper portfolios;
    private final PortfolioConfigurationMapper configurations;
    private final Clock clock;

    /** P owns binding/cancellation facts; S invokes only this registered boundary. */
    public PortfolioEnvironmentAdapter(PortfolioStrategyStateReader state, PortfolioStrategyBindingMapper bindings,
            PortfolioMapper portfolios, PortfolioConfigurationMapper configurations, Clock clock) {
        this.state = state;
        this.bindings = bindings;
        this.portfolios = portfolios;
        this.configurations = configurations;
        this.clock = clock;
    }

    /** Mutually exclusive S environment identity. */
    @Override
    public String environment() {
        return "INDEPENDENT_PORTFOLIO";
    }

    /** P always follows the trusted server clock, unlike historical B attempts. */
    @Override
    public LocalDateTime logicalTime(StrategyInstance instance) {
        return state.now();
    }

    /** Remote preparation is outside S gate/claim transactions. */
    @Override
    public JsonNode read(StrategyInstance instance, LocalDateTime time) {
        return state.parse(state.prepare(instance, time).getStateJson());
    }

    /** Short local recheck, including original IDs and snapshot revisions. */
    @Override
    public JsonNode lock(StrategyInstance instance, LocalDateTime time) {
        return state.parse(state.locked(instance, time).getStateJson());
    }

    /** Lifetime uniqueness also fences STOPPED duplicates and generic S create calls. */
    @Override
    public void created(StrategyInstance instance) {
        PortfolioStrategyBinding old = bindings.selectById(instance.getExecutionObjectId());
        if (old != null) {
            throw new BusinessException(40901, "组合已有固定运行实例，请恢复原实例");
        }
        PortfolioStrategyBinding binding = new PortfolioStrategyBinding();
        binding.setPortfolioId(instance.getExecutionObjectId());
        binding.setInstanceId(instance.getId());
        bindings.insert(binding);
    }

    /** Pause cancels only future configurations; effective history continues valuing. */
    @Override
    public void stopped(StrategyInstance instance) {
        Portfolio p = StrategyArtifactLocks.available(() -> portfolios.lockNowait(instance.getExecutionObjectId()), "组合正在修改，请稍后重试");
        if (p == null) {
            throw new BusinessException(40401, "组合不存在");
        }
        LocalDateTime at = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        for (PortfolioConfiguration configuration : configurations.history(p.getId())) {
            if ("ACCEPTED".equals(configuration.getState()) && configuration.getEffectiveAt().isAfter(at)) {
                if (configurations.endPending(configuration.getId(), "CANCELLED", at, null) != 1) {
                    throw new BusinessException(40901, "待生效配置已变化");
                }
            }
        }
        boolean hasEffective = configurations.history(p.getId()).stream().anyMatch(c ->
            "ACCEPTED".equals(c.getState()) && !c.getEffectiveAt().isAfter(at));
        p.setStatus(hasEffective ? "PUBLISHED" : "DRAFT");
        p.setUpdatedAt(at);
        if (portfolios.replace(p) != 1) {
            throw new BusinessException(40902, "组合已变更");
        }
    }
}
