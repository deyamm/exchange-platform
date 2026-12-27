package com.exchange.platform.research.service.support;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Feedback;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Reference;
import com.exchange.platform.research.entity.PortfolioAdoption;
import com.exchange.platform.research.entity.PortfolioConfiguration;
import com.exchange.platform.research.entity.PortfolioSnapshot;
import com.exchange.platform.research.mapper.PortfolioAdoptionMapper;
import com.exchange.platform.research.mapper.PortfolioConfigurationMapper;
import com.exchange.platform.research.mapper.PortfolioSnapshotMapper;

/** P-owned original adoption/configuration/NAV references; no source I/O or S ledger copies. */
@Component
public class PortfolioFeedbackProvider implements StrategyFeedbackProvider {
    private final PortfolioAdoptionMapper adoptions;
    private final PortfolioConfigurationMapper configurations;
    private final PortfolioSnapshotMapper snapshots;
    private final Clock clock;

    /** Existing S SPI receives only bounded P references and exact scope. */
    public PortfolioFeedbackProvider(PortfolioAdoptionMapper adoptions, PortfolioConfigurationMapper configurations,
            PortfolioSnapshotMapper snapshots, Clock clock) {
        this.adoptions = adoptions;
        this.configurations = configurations;
        this.snapshots = snapshots;
        this.clock = clock;
    }

    /** Only the independent theoretical environment is registered here. */
    @Override
    public String environment() {
        return "INDEPENDENT_PORTFOLIO";
    }

    /** Dynamic lifecycle comes from original P rows; original contents remain immutable. */
    @Override
    public List<Feedback> read(Scope scope) {
        PortfolioAdoption a = adoptions.selectOne(new QueryWrapper<PortfolioAdoption>().eq("decision_id", scope.decisionId()));
        if (a == null) {
            return List.of();
        }
        if (!environment().equals(scope.environment()) || !a.getInstanceId().equals(scope.instanceId())
                || !a.getPortfolioId().equals(scope.executionObjectId()) || !a.getAttemptId().equals(scope.environmentAttemptId())) {
            throw new BusinessException(40901, "P原反馈Scope不匹配");
        }
        List<Reference> refs = new ArrayList<>();
        refs.add(new Reference("RESULT", a.getId()));
        if (a.getStateId() != null) {
            refs.add(new Reference("INVESTMENT_STATE", a.getStateId()));
        }
        String execution = "NO_ACTION";
        LocalDateTime effectiveAt = null;
        long revision = 0;
        if (a.getConfigurationId() != null) {
            PortfolioConfiguration c = configurations.selectById(a.getConfigurationId());
            if (c == null || !a.getPortfolioId().equals(c.getPortfolioId())) {
                throw new BusinessException(40901, "P原反馈配置缺失");
            }
            execution = !"ACCEPTED".equals(c.getState()) ? c.getState()
                : c.getEffectiveAt().isAfter(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)) ? "PENDING" : "EFFECTIVE";
            effectiveAt = c.getEffectiveDate().atTime(9, 15);
            revision = "PENDING".equals(execution) ? 0 : "EFFECTIVE".equals(execution) ? 1 : 2;
            refs.add(new Reference("CONFIGURATION", c.getId()));
            List<PortfolioSnapshot> rows = snapshots.selectList(new QueryWrapper<PortfolioSnapshot>()
                .eq("portfolio_id", a.getPortfolioId()).eq("configuration_id", c.getId())
                .orderByDesc("trade_date", "revision").last("LIMIT 90"));
            for (PortfolioSnapshot snapshot : rows) {
                refs.add(new Reference("PERFORMANCE", snapshot.getId()));
                revision += snapshot.getRevision();
            }
        }
        return List.of(new Feedback("P", a.getId(), revision, a.getDecisionId(), a.getInstanceId(), environment(),
            a.getPortfolioId(), a.getAttemptId(), "ADOPTED".equals(a.getAdoptionStatus()) ? "ADOPTED" : "REJECTED",
            execution, effectiveAt, a.getReason(), List.copyOf(refs)));
    }
}
