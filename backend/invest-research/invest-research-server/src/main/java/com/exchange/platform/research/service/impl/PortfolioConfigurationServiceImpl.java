package com.exchange.platform.research.service.impl;

import com.exchange.platform.research.service.support.AccountPortfolioIdentity;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.research.api.response.PortfolioConfigurationStateView;
import com.exchange.platform.research.api.response.PortfolioConfigurationView;
import com.exchange.platform.research.api.response.PortfolioDraftView;
import com.exchange.platform.research.api.response.PortfolioTargetView;
import com.exchange.platform.research.entity.Portfolio;
import com.exchange.platform.research.entity.PortfolioConfiguration;
import com.exchange.platform.research.entity.PortfolioConfigurationMember;
import com.exchange.platform.research.entity.PortfolioDraftMember;
import com.exchange.platform.research.mapper.PortfolioConfigurationMapper;
import com.exchange.platform.research.mapper.PortfolioConfigurationMemberMapper;
import com.exchange.platform.research.mapper.PortfolioDraftMemberMapper;
import com.exchange.platform.research.mapper.PortfolioMapper;
import com.exchange.platform.research.service.PortfolioConfigurationService;
import com.exchange.platform.research.service.support.PortfolioMemberResolver;
import com.exchange.platform.research.service.support.PortfolioWeightRules;
import com.exchange.platform.research.service.support.PublishedTradingCalendar;
import com.exchange.platform.research.service.support.TradingDayWindow;

/** 配置写入与主档/草稿共用数据库行锁和事务；不存在策略或账户依赖。 */
@Service
@Transactional
public class PortfolioConfigurationServiceImpl implements PortfolioConfigurationService {
    private final PortfolioMapper portfolios;
    private final PortfolioDraftMemberMapper drafts;
    private final PortfolioConfigurationMapper configurations;
    private final PortfolioConfigurationMemberMapper members;
    private final PortfolioMemberResolver resolver;
    private final PortfolioWeightRules weights;
    private final PublishedTradingCalendar calendar;
    private final TradingDayWindow window;
    private final Clock clock;

    public PortfolioConfigurationServiceImpl(PortfolioMapper portfolios, PortfolioDraftMemberMapper drafts,
            PortfolioConfigurationMapper configurations, PortfolioConfigurationMemberMapper members,
            PortfolioMemberResolver resolver, PortfolioWeightRules weights, PublishedTradingCalendar calendar,
            TradingDayWindow window, Clock clock) {
        this.portfolios = portfolios;
        this.drafts = drafts;
        this.configurations = configurations;
        this.members = members;
        this.resolver = resolver;
        this.weights = weights;
        this.calendar = calendar;
        this.window = window;
        this.clock = clock;
    }

    /** {@inheritDoc} */
    @Override
    public PortfolioConfigurationStateView state(String id, int pageNo, int pageSize) {
        AccountPortfolioIdentity.requireIndependent(id);
        if (pageNo < 1 || pageSize < 1 || pageSize > 100) throw new BusinessException(40001, "配置历史分页超出范围");
        return state(require(portfolios.lockById(id)), now(), pageNo, pageSize);
    }

    /** {@inheritDoc} */
    @Override
    public PortfolioConfigurationStateView submit(String id, long version) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio portfolio = locked(id, version);
        writable(portfolio);
        // 手工提交不再替换待生效项；共用主档行锁使并发提交仍至多接受一个待生效配置。
        LocalDateTime submittedAfter = utc(now());
        if (configurations.history(id).stream().anyMatch(configuration ->
                "ACCEPTED".equals(configuration.getState()) && configuration.getEffectiveAt().isAfter(submittedAfter))) {
            throw new BusinessException(40903, "存在未生效配置，请待其生效或撤销后再提交");
        }
        List<PortfolioDraftMember> rows = drafts.selectByPortfolio(id);
        MarketAssetType type = validate(portfolio, rows);
        // 校验或日历HTTP跨越切换点时，必须按实际完成校验后的窗口重新复核身份。
        for (int attempt = 0; attempt < 3; attempt++) {
            Instant before = now();
            var days = calendar.read(before.atZone(TradingDayWindow.ZONE).toLocalDate(), true);
            LocalDate effective = window.next(before, days);
            List<PortfolioTargetView> targets = rows.stream()
                .map(row -> resolver.resolveAt(type, row.getAssetCode(), effective)).toList();
            Instant submitted = now();
            if (!window.next(submitted, days).equals(effective)) continue;
            freeze(portfolio, rows, targets, type, effective, submitted);
            return state(portfolio, submitted, 1, 20);
        }
        throw new BusinessException(50301, "提交校验跨越生效窗口，请重新确认后重试");
    }

    /** Shared immutable freezer; caller holds P and has completed operation-specific admission. */
    private String freeze(Portfolio portfolio, List<PortfolioDraftMember> rows, List<PortfolioTargetView> targets,
            MarketAssetType type, LocalDate effective, Instant submitted) {
        LocalDateTime at = utc(submitted);
        String newId = IdGenerator.generate("PCFG");
        for (PortfolioConfiguration old : configurations.history(portfolio.getId())) {
            if ("ACCEPTED".equals(old.getState()) && old.getEffectiveDate().equals(effective)) {
                end(old, "REPLACED", at, newId);
            }
        }
        PortfolioConfiguration configuration = new PortfolioConfiguration();
        configuration.setId(newId);
        configuration.setPortfolioId(portfolio.getId());
        configuration.setSourceVersion(portfolio.getVersion());
        configuration.setAssetType(type.name());
        configuration.setSubmittedAt(at);
        configuration.setEffectiveDate(effective);
        configuration.setEffectiveAt(utc(window.cutover(effective)));
        configuration.setState("ACCEPTED");
        configuration.setActiveSlot(effective);
        configurations.insert(configuration);
        for (int index = 0; index < rows.size(); index++) {
            PortfolioDraftMember draft = rows.get(index);
            PortfolioConfigurationMember frozen = new PortfolioConfigurationMember();
            frozen.setId(IdGenerator.generate("PCMEM"));
            frozen.setConfigurationId(newId);
            frozen.setAssetType(type.name());
            frozen.setAssetCode(draft.getAssetCode());
            frozen.setAssetName(targets.get(index).assetName());
            frozen.setWeightRatio(draft.getWeightRatio());
            frozen.setOrderIndex(index);
            members.insert(frozen);
        }
        portfolio.setFixedAssetType(type.name());
        portfolio.setStatus("PUBLISHED");
        replace(portfolio, submitted);
        return configuration.getId();
    }

    /** Strategy path cannot be reached by hand-written draft/submit endpoints. Ratios retain Runner's 18 places. */
    @Override
    public String acceptStrategy(Portfolio portfolio, com.fasterxml.jackson.databind.JsonNode configuration,
            java.util.Map<String, PortfolioTargetView> targets, LocalDate effective, Instant submitted) {
        if (!"STRATEGY".equals(portfolio.getPortfolioType()) || !"INDEPENDENT".equals(portfolio.getSource())
                || "ARCHIVED".equals(portfolio.getStatus()) || !"STOCK".equals(portfolio.getAssetTypes())) {
            throw new BusinessException(40903, "当前组合不接受策略配置");
        }
        java.util.TreeSet<String> codes = new java.util.TreeSet<>();
        configuration.path("weights").fieldNames().forEachRemaining(codes::add);
        com.exchange.platform.research.service.support.StrategyRunnerProtocol.verifyConfiguration(configuration, codes);
        if (codes.size() > 500 || !targets.keySet().equals(codes)) {
            throw new BusinessException(40001, "策略配置超出P有界成员能力或缺少受信身份");
        }
        List<PortfolioDraftMember> rows = new ArrayList<>();
        List<PortfolioTargetView> frozen = new ArrayList<>();
        for (String code : codes) {
            PortfolioDraftMember row = new PortfolioDraftMember();
            row.setAssetType("STOCK");
            row.setAssetCode(code);
            row.setWeightRatio(new BigDecimal(configuration.path("weights").path(code).asText()));
            rows.add(row);
            frozen.add(targets.get(code));
        }
        return freeze(portfolio, rows, frozen, MarketAssetType.STOCK, effective, submitted);
    }

    /** {@inheritDoc} */
    @Override
    public PortfolioConfigurationStateView cancel(String id, String configurationId, long version) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio portfolio = locked(id, version);
        writable(portfolio);
        List<PortfolioConfiguration> history = configurations.history(id);
        PortfolioConfiguration configuration = history.stream().filter(item -> item.getId().equals(configurationId))
            .findFirst().orElseThrow(() -> new BusinessException(40401, "配置记录不存在"));
        Instant at = now();
        end(configuration, "CANCELLED", utc(at), null);
        if (history.stream().noneMatch(item -> !item.getId().equals(configurationId) && "ACCEPTED".equals(item.getState()))) {
            portfolio.setStatus("DRAFT");
        }
        replace(portfolio, at);
        return state(portfolio, at, 1, 20);
    }

    /** {@inheritDoc} */
    @Override
    public void prepareArchive(Portfolio portfolio) {
        Instant before = now();
        LocalDate date = before.atZone(TradingDayWindow.ZONE).toLocalDate();
        // 从未发布的空主档没有估值截止，不引入可选日历依赖。
        List<PortfolioConfiguration> history = configurations.history(portfolio.getId());
        LocalDate cutoff = history.stream().anyMatch(item -> "ACCEPTED".equals(item.getState()))
            ? window.lastOnOrBefore(date, calendar.read(date, false)) : null;
        Instant at = now();
        if (!at.atZone(TradingDayWindow.ZONE).toLocalDate().equals(date)) {
            throw new BusinessException(50301, "归档跨越业务日期，请重试以固定准确截止日");
        }
        for (PortfolioConfiguration item : history) {
            if ("ACCEPTED".equals(item.getState()) && item.getEffectiveAt().isAfter(utc(at))) {
                end(item, "CANCELLED", utc(at), null);
            }
        }
        portfolio.setArchivedAt(utc(at));
        boolean hasEffective = history.stream().anyMatch(item -> "ACCEPTED".equals(item.getState())
            && !item.getEffectiveAt().isAfter(utc(at)));
        portfolio.setValuationCutoffDate(hasEffective ? cutoff : null);
    }

    /** 完整性与每项精度/身份类别均在锁内重查，禁止只信任草稿标记。 */
    private MarketAssetType validate(Portfolio portfolio, List<PortfolioDraftMember> rows) {
        if (rows.size() > 500) {
            throw new BusinessException(40001, "发布配置最多500个成员");
        }
        // G4无成员观察日需要真实全现金配置；已固定股票类别不能因清空草稿而丢失。
        String emptyType = portfolio.getFixedAssetType() == null ? portfolio.getAssetTypes() : portfolio.getFixedAssetType();
        if (rows.isEmpty() && !"STOCK".equals(emptyType)) {
            throw new BusinessException(40001, "无成员配置仅适用于已确定股票类别的全现金组合");
        }
        MarketAssetType type = MarketAssetType.valueOf(rows.isEmpty() ? emptyType : rows.get(0).getAssetType());
        if (type != MarketAssetType.STOCK && type != MarketAssetType.INDEX) {
            throw new BusinessException(40001, "配置仅支持股票或指数");
        }
        if (portfolio.getFixedAssetType() != null && !portfolio.getFixedAssetType().equals(type.name())
                || !portfolio.getAssetTypes().isBlank() && !portfolio.getAssetTypes().equals(type.name())) {
            throw new BusinessException(40001, "配置类别与组合固定类别不一致");
        }
        HashSet<String> identities = new HashSet<>();
        List<PortfolioDraftView.Member> views = new ArrayList<>();
        for (PortfolioDraftMember row : rows) {
            if (!type.name().equals(row.getAssetType()) || !identities.add(row.getAssetCode())) {
                throw new BusinessException(40001, "配置不能混类或重复成员");
            }
            BigDecimal percent = row.getWeightRatio().movePointRight(2);
            try { weights.validateWeight(percent); }
            catch (IllegalArgumentException invalid) { throw new BusinessException(40001, invalid.getMessage()); }
            views.add(new PortfolioDraftView.Member(type, row.getAssetCode(), row.getAssetName(),
                percent.toPlainString(), row.getOrderIndex()));
        }
        PortfolioDraftView result = weights.evaluate(portfolio.getVersion(), views, type);
        if (!result.validForSubmission()) throw new BusinessException(40001, String.join("；", result.validationErrors()));
        return type;
    }

    /** 动态状态仅由冻结切换时刻和原记录派生，读取不产生写入/重新取数。 */
    private PortfolioConfigurationStateView state(Portfolio portfolio, Instant at, int pageNo, int pageSize) {
        List<PortfolioConfiguration> history = configurations.history(portfolio.getId());
        List<PortfolioConfiguration> accepted = history.stream().filter(item -> "ACCEPTED".equals(item.getState())).toList();
        PortfolioConfiguration effective = "ARCHIVED".equals(portfolio.getStatus()) ? null : accepted.stream()
            .filter(item -> !item.getEffectiveAt().isAfter(utc(at))).reduce((first, second) -> second).orElse(null);
        List<PortfolioConfigurationView> pending = accepted.stream()
            .filter(item -> item.getEffectiveAt().isAfter(utc(at)))
            .map(item -> configurationView(item, accepted, effective, portfolio, at)).toList();
        List<PortfolioConfigurationView> page = new ArrayList<>();
        long from = (pageNo - 1L) * pageSize;
        for (long index = from; index < Math.min(from + pageSize, history.size()); index++) {
            page.add(configurationView(history.get(history.size() - 1 - (int) index), accepted, effective, portfolio, at));
        }
        return new PortfolioConfigurationStateView(portfolio.getVersion(), at, portfolio.getFixedAssetType(),
            accepted.isEmpty() ? null : "1.0", accepted.isEmpty() ? null : accepted.get(0).getEffectiveDate(),
            portfolio.getArchivedAt() == null ? null : portfolio.getArchivedAt().toInstant(ZoneOffset.UTC),
            portfolio.getValuationCutoffDate(), effective == null ? null
                : configurationView(effective, accepted, effective, portfolio, at), pending, page,
            history.size(), pageNo, pageSize);
    }

    private PortfolioConfigurationView configurationView(PortfolioConfiguration row,
            List<PortfolioConfiguration> accepted, PortfolioConfiguration effective, Portfolio portfolio, Instant at) {
        boolean active = "ACCEPTED".equals(row.getState());
        boolean pending = active && row.getEffectiveAt().isAfter(utc(at));
        String status = !active ? row.getState() : pending ? "PENDING"
            : effective != null && row.getId().equals(effective.getId()) ? "EFFECTIVE" : "HISTORICAL";
        LocalDate until = active ? accepted.stream().filter(item -> item.getEffectiveDate().isAfter(row.getEffectiveDate()))
            .map(PortfolioConfiguration::getEffectiveDate).findFirst().orElse(null) : null;
        if (active && portfolio.getValuationCutoffDate() != null) {
            LocalDate end = portfolio.getValuationCutoffDate().plusDays(1);
            if (until == null || end.isBefore(until)) until = end;
        }
        List<PortfolioDraftView.Member> frozen = members.members(row.getId()).stream().map(member ->
            new PortfolioDraftView.Member(MarketAssetType.valueOf(member.getAssetType()), member.getAssetCode(),
                member.getAssetName(), ("CUSTOM".equals(portfolio.getPortfolioType())
                    ? member.getWeightRatio().movePointRight(2).setScale(12, java.math.RoundingMode.UNNECESSARY)
                    : member.getWeightRatio().movePointRight(2)).toPlainString(), member.getOrderIndex())).toList();
        BigDecimal total = frozen.stream().map(item -> new BigDecimal(item.weightPercent())).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new PortfolioConfigurationView(row.getId(), row.getSourceVersion(), MarketAssetType.valueOf(row.getAssetType()),
            row.getSubmittedAt().toInstant(ZoneOffset.UTC), row.getEffectiveDate(), row.getEffectiveAt().toInstant(ZoneOffset.UTC),
            status, row.getEndedAt() == null ? null : row.getEndedAt().toInstant(ZoneOffset.UTC), row.getReplacedBy(),
            active ? row.getEffectiveDate() : null, until, frozen,
            "STOCK".equals(row.getAssetType()) ? new BigDecimal("100").subtract(total).toPlainString() : null,
            pending && "CUSTOM".equals(portfolio.getPortfolioType()) && !"ARCHIVED".equals(portfolio.getStatus()));
    }

    private void end(PortfolioConfiguration row, String state, LocalDateTime at, String replacement) {
        if (!"ACCEPTED".equals(row.getState()) || !row.getEffectiveAt().isAfter(at)
                || configurations.endPending(row.getId(), state, at, replacement) != 1) {
            throw new BusinessException(40903, "配置已生效或已被替换/撤销，请重新加载");
        }
    }

    private Portfolio locked(String id, long version) {
        Portfolio portfolio = require(portfolios.lockById(id));
        if (version < 1 || portfolio.getVersion() != version) throw new BusinessException(40902, "组合已变更，请重新加载后操作");
        return portfolio;
    }

    private Portfolio require(Portfolio portfolio) {
        if (portfolio == null) throw new BusinessException(40401, "组合不存在");
        return portfolio;
    }

    private void writable(Portfolio portfolio) {
        if (!"CUSTOM".equals(portfolio.getPortfolioType()) || !"INDEPENDENT".equals(portfolio.getSource())
                || !("DRAFT".equals(portfolio.getStatus()) || "PUBLISHED".equals(portfolio.getStatus()))) {
            throw new BusinessException(40903, "当前组合不允许发布、调仓或撤销配置");
        }
    }

    private void replace(Portfolio portfolio, Instant at) {
        portfolio.setUpdatedAt(utc(at));
        if (portfolios.replace(portfolio) != 1) throw new BusinessException(40902, "组合已变更，请重新加载后操作");
        portfolio.setVersion(portfolio.getVersion() + 1);
    }

    private Instant now() { return clock.instant().truncatedTo(ChronoUnit.MILLIS); }
    private LocalDateTime utc(Instant at) { return LocalDateTime.ofInstant(at, ZoneOffset.UTC); }
}
