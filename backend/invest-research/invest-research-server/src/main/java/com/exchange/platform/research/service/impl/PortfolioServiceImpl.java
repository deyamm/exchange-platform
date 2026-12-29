package com.exchange.platform.research.service.impl;

import com.exchange.platform.research.service.AccountPortfolioService;
import com.exchange.platform.research.api.response.AccountView;
import com.exchange.platform.research.api.response.AccountPortfolioView;
import com.exchange.platform.research.service.support.AccountPortfolioIdentity;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.exchange.platform.research.service.StrategyVersionService;
import com.exchange.platform.research.service.StrategyRunnerService;
import com.exchange.platform.research.service.StrategyIdentityService;
import com.exchange.platform.research.api.response.StrategyVersionView;
import com.exchange.platform.research.api.response.PortfolioStrategyView;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.research.api.request.PortfolioCopyRequest;
import com.exchange.platform.research.api.request.PortfolioSaveRequest;
import com.exchange.platform.research.api.response.PortfolioAssetCapabilityView;
import com.exchange.platform.research.api.response.PortfolioView;
import com.exchange.platform.research.entity.Portfolio;
import com.exchange.platform.research.mapper.PortfolioMapper;
import com.exchange.platform.research.service.PortfolioService;
import com.exchange.platform.research.service.support.PortfolioAssetPolicy;
import com.exchange.platform.research.service.support.PortfolioBenchmarkResolver;
import com.exchange.platform.research.service.support.PortfolioMemberResolver;
import com.exchange.platform.research.service.support.PortfolioWeightRules;
import com.exchange.platform.research.mapper.PortfolioDraftMemberMapper;
import com.exchange.platform.research.entity.PortfolioDraftMember;
import com.exchange.platform.research.api.request.PortfolioDraftRequest;
import com.exchange.platform.research.api.response.PortfolioDraftView;
import com.exchange.platform.research.api.response.PortfolioTargetView;

/** P主档与草稿事务；策略关联通过S公开服务校验，不创建运行或账户事实。 */
@Service
@Transactional(readOnly = true)
public class PortfolioServiceImpl implements PortfolioService {
    private final PortfolioMapper mapper;
    private final AccountPortfolioService accountPortfolios;
    private final PortfolioAssetPolicy assets;
    private final PortfolioBenchmarkResolver benchmarks;
    private final PortfolioDraftMemberMapper members;
    private final PortfolioMemberResolver memberResolver;
    private final PortfolioWeightRules weights;
    private final com.exchange.platform.research.service.PortfolioConfigurationService configurations;
    private final com.exchange.platform.research.mapper.PortfolioSnapshotMapper snapshots;

    private final StrategyVersionService versions;
    private final StrategyRunnerService runner;
    private final StrategyIdentityService strategies;
    private final TransactionTemplate referenceTransaction;
    private final com.exchange.platform.research.service.PortfolioStrategyService strategyRuntime;
    private final com.exchange.platform.research.mapper.PortfolioStrategyBindingMapper strategyBindings;

    /** P owns identity; S owns fixed logic and byte retention. */
    public PortfolioServiceImpl(PortfolioMapper mapper, PortfolioAssetPolicy assets,
            PortfolioBenchmarkResolver benchmarks, PortfolioDraftMemberMapper members,
            PortfolioMemberResolver memberResolver, PortfolioWeightRules weights,
            com.exchange.platform.research.service.PortfolioConfigurationService configurations,
            com.exchange.platform.research.mapper.PortfolioSnapshotMapper snapshots,
            StrategyVersionService versions, StrategyRunnerService runner, StrategyIdentityService strategies,
            PlatformTransactionManager manager,
            com.exchange.platform.research.service.PortfolioStrategyService strategyRuntime,
            com.exchange.platform.research.mapper.PortfolioStrategyBindingMapper strategyBindings,
            AccountPortfolioService accountPortfolios) {
        this.accountPortfolios = accountPortfolios;
        this.mapper = mapper;
        this.strategyRuntime = strategyRuntime;
        this.strategyBindings = strategyBindings;
        this.assets = assets;
        this.benchmarks = benchmarks;
        this.members = members;
        this.memberResolver = memberResolver;
        this.weights = weights;
        this.configurations = configurations;
        this.snapshots = snapshots;
        this.versions = versions;
        this.runner = runner;
        this.strategies = strategies;
        referenceTransaction = new TransactionTemplate(manager);
        referenceTransaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        referenceTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** {@inheritDoc} */
    @Override
    public List<PortfolioAssetCapabilityView> capabilities() {
        return assets.capabilities();
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<PortfolioView> page(String keyword, String portfolioType, String source,
            MarketAssetType assetType, String status, int pageNo, int pageSize) {
        if (pageNo < 1 || pageSize < 1 || pageSize > 100 || keyword != null && keyword.length() > 100) {
            throw new BusinessException(40001, "分页或关键词超出范围");
        }
        validateFilter(portfolioType, Set.of("CUSTOM", "STRATEGY"), "组合类型");
        validateFilter(source, Set.of("INDEPENDENT", "ACCOUNT"), "组合来源");
        validateFilter(status, Set.of("DRAFT", "PUBLISHED", "ARCHIVED", "ENABLED", "DISABLED"), "来源状态");
        QueryWrapper<Portfolio> query = new QueryWrapper<Portfolio>().eq("source", "INDEPENDENT");
        if (keyword != null && !keyword.isBlank()) {
            query.and(group -> group.like("name", keyword.trim()).or().like("code", keyword.trim()));
        }
        query.eq(portfolioType != null && !portfolioType.isBlank(), "portfolio_type", portfolioType)
            .eq(status != null && !status.isBlank(), "status", status);
        if (assetType != null) {
            query.apply("(fixed_asset_type={0} OR FIND_IN_SET({0}, asset_types) > 0 OR EXISTS (SELECT 1 FROM "
                + "research_portfolio_draft_member d WHERE d.portfolio_id = research_portfolio.id AND d.asset_type = {0}))",
                assetType.name());
        }
        boolean includeIndependent = !"ACCOUNT".equals(source);
        boolean includeAccount = !"INDEPENDENT".equals(source);
        long independentTotal = includeIndependent ? mapper.selectCount(query) : 0;
        long accountTotal = includeAccount ? accountPortfolios.count(keyword, portfolioType, assetType, status) : 0;
        long offset = ((long) pageNo - 1) * pageSize;
        List<PortfolioView> rows = new java.util.ArrayList<>();
        // 来源是首排序键，源内created_at/id倒序；跨边界只取本页所需数据。
        if (includeIndependent && offset < independentTotal) {
            rows.addAll(mapper.selectList(query.orderByDesc("created_at", "id")
                .last("LIMIT " + offset + "," + pageSize)).stream().map(this::view).toList());
        }
        if (includeAccount && rows.size() < pageSize && offset + rows.size() < independentTotal + accountTotal) {
            long accountOffset = Math.max(0, offset - independentTotal);
            rows.addAll(accountPortfolios.slice(keyword, portfolioType, assetType, status, accountOffset,
                pageSize - rows.size()).stream().map(this::accountView).toList());
        }
        return new PageResult<>(pageNo, pageSize, independentTotal + accountTotal, rows);
    }

    /** {@inheritDoc} */
    @Override
    public PortfolioView get(String id) {
        return AccountPortfolioIdentity.isAccount(id)
            ? accountView(accountPortfolios.get(AccountPortfolioIdentity.accountId(id)))
            : view(require(mapper.selectById(id)));
    }

    /** {@inheritDoc} */
    @Override
    public AccountPortfolioView.Detail account(String id, int pageNo, int pageSize) {
        return accountPortfolios.detail(AccountPortfolioIdentity.accountId(id), pageNo, pageSize);
    }

    /** H-08只读聚合仍由H事实服务校验账户身份与原日终。 */
    @Override
    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public com.exchange.platform.research.api.response.DailyAccountSummaryView summarizeAccounts(
            java.util.List<String> accountIds, java.time.LocalDate tradeDate) {
        return accountPortfolios.summarize(accountIds, tradeDate);
    }

    /** H原事实只读投影到统一P契约，不复制资产或伪造独立配置。 */
    private PortfolioView accountView(AccountPortfolioView source) {
        AccountView account = source.account();
        PortfolioView.Benchmark benchmark = account.benchmark() == null ? null : new PortfolioView.Benchmark(
            MarketAssetType.INDEX, account.benchmark().targetCode(), account.benchmark().targetName());
        return new PortfolioView(AccountPortfolioIdentity.of(account.id()),
            account.code(), account.name(), account.description(), account.managementMode(), "ACCOUNT",
            List.of(MarketAssetType.STOCK), "TRADABLE", benchmark, account.status(), account.version(), "STOCK",
            source.memberCount(), source.netValue() == null ? null : java.time.LocalDate.parse(source.latestSnapshot().tradeDate()),
            source.netValue() == null ? null : new BigDecimal(source.netValue()),
            source.returnRate() == null ? null : new BigDecimal(source.returnRate()), source.valuationUnavailableReason(),
            new PortfolioView.Operations(false, false, false, false), source.strategyId(), source.strategyVersion(),
            source.strategyVersionId(), source.createdAt(), source.updatedAt(), account.id());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public PortfolioView create(PortfolioSaveRequest request) {
        validateInput(request);
        Portfolio portfolio = fresh(request.code(), request.name());
        apply(portfolio, request);
        if ("STRATEGY".equals(request.portfolioType())) {
            StrategyVersionView fixed = versions.get(request.strategyId(), request.strategyVersion());
            runner.inspectConfiguration(fixed.strategyId(), fixed.version(), "INDEPENDENT_PORTFOLIO");
            portfolio.setPortfolioType("STRATEGY");
            portfolio.setAssetTypes(fixed.snapshot().path("assetTypes").path(0).asText());
            portfolio.setStrategyId(fixed.strategyId());
            portfolio.setStrategyVersion(fixed.version());
            portfolio.setStrategyVersionId(fixed.id());
            return referenceTransaction.execute(status -> {
                mapper.lockArtifactGate();
                versions.requireActiveRetained(fixed.id());
                insert(portfolio);
                return view(portfolio);
            });
        }
        return referenceTransaction.execute(status -> {
            insert(portfolio);
            return view(portfolio);
        });
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PortfolioView update(String id, PortfolioSaveRequest request) {
        AccountPortfolioIdentity.requireIndependent(id);
        validateInput(request);
        Portfolio portfolio = locked(id, request.version());
        editable(portfolio);
        if (!normalizedCode(request.code()).equals(portfolio.getCode())) {
            throw new BusinessException(40001, "组合编码创建后不可更改");
        }
        if ("STRATEGY".equals(portfolio.getPortfolioType())) {
            if (!"STRATEGY".equals(request.portfolioType())
                    || !portfolio.getStrategyId().equals(request.strategyId())
                    || !portfolio.getStrategyVersion().equals(request.strategyVersion())
                    || !types(portfolio).equals(request.assetTypes())) {
                throw new BusinessException(40001, "策略组合类别及固定版本关联不可更改");
            }
            apply(portfolio, request);
            replace(portfolio);
            return view(portfolio);
        }
        if ("STRATEGY".equals(request.portfolioType())) {
            throw new BusinessException(40001, "组合类型创建后不可更改");
        }
        if (portfolio.getFixedAssetType() != null && !types(portfolio).equals(assets.validate(request.assetTypes()))) {
            throw new BusinessException(40001, "首次发布后不可更改类别限定，撤销或清空草稿也不解除");
        }
        List<PortfolioDraftMember> existingMembers = members.selectByPortfolio(id);
        if (!existingMembers.isEmpty() && request.assetTypes() != null && !request.assetTypes().isEmpty()
                && !request.assetTypes().get(0).name().equals(existingMembers.get(0).getAssetType())) {
            throw new BusinessException(40001, "移除草稿成员后才能更改组合资产类别");
        }
        apply(portfolio, request);
        replace(portfolio);
        return view(portfolio);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PortfolioView copy(String id, PortfolioCopyRequest request) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio source = locked(id, request.version());
        manual(source);
        Portfolio portfolio = fresh(request.code(), request.name());
        PortfolioSaveRequest.Benchmark benchmark = source.getBenchmarkCode() == null ? null
            : new PortfolioSaveRequest.Benchmark(MarketAssetType.INDEX, source.getBenchmarkCode());
        PortfolioSaveRequest input = new PortfolioSaveRequest(request.code(), request.name(),
            source.getDescription(), types(source), benchmark, null, "CUSTOM", "INDEPENDENT");
        validateInput(input);
        apply(portfolio, input);
        insert(portfolio);
        for (PortfolioDraftMember member : members.selectByPortfolio(source.getId())) {
            PortfolioTargetView target = memberResolver.resolve(MarketAssetType.valueOf(member.getAssetType()),
                member.getAssetCode());
            PortfolioDraftMember copy = new PortfolioDraftMember();
            copy.setId(IdGenerator.generate("PMEM"));
            copy.setPortfolioId(portfolio.getId());
            copy.setAssetType(member.getAssetType());
            copy.setAssetCode(member.getAssetCode());
            copy.setAssetName(target.assetName());
            copy.setWeightRatio(member.getWeightRatio());
            copy.setOrderIndex(member.getOrderIndex());
            members.insert(copy);
        }
        return view(portfolio);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    public PortfolioView archive(String id, long version) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio observed = require(mapper.selectById(id));
        if ("STRATEGY".equals(observed.getPortfolioType())) {
            strategyRuntime.archive(id, version);
            // NOT_SUPPORTED may retain a synchronized preflight SqlSession: read in a new transaction.
            return referenceTransaction.execute(status -> view(require(mapper.selectById(id))));
        }
        return referenceTransaction.execute(status -> {
            Portfolio portfolio = lifecycleLocked(id, version);
            editable(portfolio);
            configurations.prepareArchive(portfolio);
            portfolio.setStatus("ARCHIVED");
            replace(portfolio);
            return view(portfolio);
        });
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public void delete(String id, long version) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio portfolio = lifecycleLocked(id, version);
        if (!operations(portfolio).canDelete()) {
            throw new BusinessException(40903, "已发布、留有发布历史或已归档的组合不可删除");
        }
        members.deleteByPortfolio(portfolio.getId());
        mapper.deleteById(portfolio.getId());
    }

    /** 获取真实草稿成员与当前版本。 */
    @Override
    public PortfolioDraftView draft(String id) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio portfolio = require(mapper.selectById(id));
        manual(portfolio);
        return evaluate(portfolio);
    }

    /** 在主档行锁内原子替换成员集合；A读取失败时本地事务不留下部分成员。 */
    @Override
    @Transactional
    public PortfolioDraftView saveDraft(String id, PortfolioDraftRequest request) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio portfolio = locked(id, request.version());
        manual(portfolio);
        editable(portfolio);
        List<PortfolioDraftRequest.Member> inputs = request.members();
        if (inputs == null || inputs.size() > 500 || inputs.stream().anyMatch(item -> item == null
                || item.assetType() == null || item.assetCode() == null)) {
            throw new BusinessException(40001, "草稿成员列表不能为空");
        }
        Set<String> identities = inputs.stream()
            .map(item -> item.assetType().name() + "\u0000" + item.assetCode()).collect(Collectors.toSet());
        if (identities.size() != inputs.size()) {
            throw new BusinessException(40001, "草稿中不能重复添加同一类型和编码的标的");
        }
        List<MarketAssetType> types = inputs.stream().map(PortfolioDraftRequest.Member::assetType).distinct().toList();
        assets.validate(types);
        if (types.size() > 1) {
            throw new BusinessException(40001, "一个组合草稿不能混合股票和指数");
        }
        if (!portfolio.getAssetTypes().isBlank() && !types.isEmpty() && !types(portfolio).contains(types.get(0))) {
            throw new BusinessException(40001, "标的类别与组合主档限定类别不一致");
        }
        if (portfolio.getFixedAssetType() != null && !types.isEmpty()
                && !portfolio.getFixedAssetType().equals(types.get(0).name())) {
            throw new BusinessException(40001, "成员类别必须保持首次发布的固定类别");
        }
        List<PortfolioDraftMember> previous = members.selectByPortfolio(id);
        if (!previous.isEmpty() && !types.isEmpty() && !previous.get(0).getAssetType().equals(types.get(0).name())) {
            throw new BusinessException(40001, "先保存空草稿后才能更改未限定组合的成员类别");
        }
        BigDecimal total = inputs.stream().map(item -> {
            try {
                return weights.validateWeight(item.weightPercent());
            } catch (IllegalArgumentException invalid) {
                throw new BusinessException(40001, invalid.getMessage());
            }
        }).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.compareTo(new BigDecimal("100")) > 0) {
            throw new BusinessException(40001, "标的权重合计不能超过100%");
        }
        // 同一行锁内按业务内容比较；名称与生成ID不属于草稿变化，数值尾零不产生新修订。
        boolean unchanged = previous.size() == inputs.size();
        for (int index = 0; unchanged && index < inputs.size(); index++) {
            PortfolioDraftMember stored = previous.get(index);
            PortfolioDraftRequest.Member input = inputs.get(index);
            unchanged = stored.getAssetType().equals(input.assetType().name())
                && stored.getAssetCode().equals(input.assetCode())
                && stored.getWeightRatio().compareTo(input.weightPercent().movePointLeft(2)) == 0;
        }
        if (unchanged) {
            return evaluate(portfolio);
        }
        List<PortfolioTargetView> resolved = inputs.stream()
            .map(item -> memberResolver.resolve(item.assetType(), item.assetCode())).toList();
        List<PortfolioDraftMember> replacement = new java.util.ArrayList<>(inputs.size());
        for (int index = 0; index < inputs.size(); index++) {
            PortfolioDraftRequest.Member input = inputs.get(index);
            PortfolioTargetView target = resolved.get(index);
            PortfolioDraftMember member = new PortfolioDraftMember();
            member.setId(IdGenerator.generate("PMEM"));
            member.setPortfolioId(id);
            member.setAssetType(target.assetType().name());
            member.setAssetCode(target.assetCode());
            member.setAssetName(target.assetName());
            member.setWeightRatio(weights.validateWeight(input.weightPercent()).movePointLeft(2));
            member.setOrderIndex(index);
            replacement.add(member);
        }
        members.deleteByPortfolio(id);
        replacement.forEach(members::insert);
        replace(portfolio);
        return evaluate(portfolio);
    }

    /** 校验版本，防止用户对过期编辑副本执行提交前判断。 */
    @Override
    public PortfolioDraftView validateDraft(String id, long version) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio portfolio = require(mapper.selectById(id));
        manual(portfolio);
        if (portfolio.getVersion() != version) {
            throw new BusinessException(40902, "组合已变更，请重新加载草稿");
        }
        editable(portfolio);
        PortfolioDraftView result = evaluate(portfolio);
        result.members().forEach(member -> memberResolver.resolve(member.assetType(), member.assetCode()));
        if (!result.validForSubmission()) {
            throw new BusinessException(40001, String.join("；", result.validationErrors()));
        }
        return result;
    }

    /** 等权只返回编辑副本的新比例，保存仍为独立显式动作。 */
    @Override
    public List<String> equalWeightDraft(String id, long version, int memberCount) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio portfolio = require(mapper.selectById(id));
        manual(portfolio);
        editable(portfolio);
        if (portfolio.getVersion() != version) {
            throw new BusinessException(40902, "组合已变更，请重新加载草稿");
        }
        if (memberCount < 1 || memberCount > 500) {
            throw new BusinessException(40001, "等权分配的成员数量须为1至500");
        }
        return weights.equalWeights(memberCount).stream().map(BigDecimal::toPlainString).toList();
    }

    /** Original metadata remains available with Python/market services offline. */
    @Override
    public PortfolioStrategyView strategy(String id) {
        AccountPortfolioIdentity.requireIndependent(id);
        Portfolio portfolio = require(mapper.selectById(id));
        if (!"STRATEGY".equals(portfolio.getPortfolioType())) {
            throw new BusinessException(40001, "自定义组合没有固定策略关联");
        }
        StrategyVersionView fixed = versions.get(portfolio.getStrategyId(), portfolio.getStrategyVersion());
        if (!fixed.id().equals(portfolio.getStrategyVersionId())) {
            throw new BusinessException(40901, "原固定策略身份不一致，禁止替代");
        }
        String status = strategies.get(fixed.strategyId()).status();
        boolean retained = versions.retained(fixed.id());
        String diagnostic = !retained ? "原固定制品已清理或缺失，不能运行；原配置仍可查看"
            : !"ACTIVE".equals(status) ? "策略已停用；原配置仍可查看"
            : strategyBindings.selectById(id) == null ? "主档尚未运行；固定配置不代表运行或数据已就绪"
            : "已建立固定运行实例；运行及采用状态见理论策略运行，数据日期见原快照";
        return new PortfolioStrategyView(fixed, status, retained, diagnostic);
    }

    /** Only CUSTOM can mutate allocation manually; request type cannot grant this capability. */
    private void manual(Portfolio portfolio) {
        if (!"CUSTOM".equals(portfolio.getPortfolioType()) || !"INDEPENDENT".equals(portfolio.getSource())) {
            throw new BusinessException(40903, "策略或账户组合不支持手工草稿、成员、权重或复制");
        }
    }

    /** Gate -> NOWAIT P row, never wait on remote work held by a basic editor. */
    private Portfolio lifecycleLocked(String id, Long version) {
        Portfolio observed = require(mapper.selectById(id));
        if (!"STRATEGY".equals(observed.getPortfolioType())) {
            return locked(id, version);
        }
        mapper.lockArtifactGate();
        Portfolio portfolio;
        try {
            portfolio = require(mapper.lockNowait(id));
        } catch (org.springframework.dao.PessimisticLockingFailureException busy) {
            throw new BusinessException(40901, "组合正在修改，请稍后重试");
        }
        if (version == null || !version.equals(portfolio.getVersion())) {
            throw new BusinessException(40902, "组合已变更，请重新加载后操作");
        }
        return portfolio;
    }

    /** 主档基础校验对所有调用方生效，不能仅依赖HTTP Bean Validation。 */
    private void validateInput(PortfolioSaveRequest request) {
        if (request == null) {
            throw new BusinessException(40001, "组合基础信息不能为空");
        }
        normalizedCode(request.code());
        if (request.name() == null || request.name().isBlank() || request.name().length() > 100
                || request.description() != null && request.description().length() > 1000) {
            throw new BusinessException(40001, "名称必填且不超过100字符，说明不超过1000字符");
        }
        if (request.portfolioType() != null && !Set.of("CUSTOM", "STRATEGY").contains(request.portfolioType())
                || request.source() != null && !"INDEPENDENT".equals(request.source())) {
            throw new BusinessException(40001, "当前仅可创建和维护独立组合");
        }
        if ("STRATEGY".equals(request.portfolioType())) {
            if (request.strategyId() == null || !request.strategyId().matches("[A-Za-z0-9-]{1,32}")
                    || request.strategyVersion() == null || !request.strategyVersion().matches("[0-9]+\\.[0-9]+\\.[0-9]+")
                    || request.strategyVersion().length() > 16
                    || request.assetTypes() != null && !request.assetTypes().isEmpty()
                        && !List.of(MarketAssetType.STOCK).equals(request.assetTypes())) {
                throw new BusinessException(40001, "须选择固定策略版本；类别由版本继承，不接受覆盖");
            }
        } else {
            if (request.strategyId() != null || request.strategyVersion() != null) {
                throw new BusinessException(40001, "自定义组合不能绑定策略版本");
            }
            assets.validate(request.assetTypes());
        }
    }

    /** 生成新身份；副作用幂等由编码唯一键保证不重复创建。 */
    private Portfolio fresh(String code, String name) {
        Portfolio portfolio = new Portfolio();
        portfolio.setId(IdGenerator.generate("PORT"));
        portfolio.setCode(normalizedCode(code));
        portfolio.setName(name.trim());
        portfolio.setPortfolioType("CUSTOM");
        portfolio.setSource("INDEPENDENT");
        portfolio.setStatus("DRAFT");
        portfolio.setVersion(1L);
        portfolio.setCreatedAt(LocalDateTime.now(ZoneOffset.UTC));
        portfolio.setUpdatedAt(portfolio.getCreatedAt());
        return portfolio;
    }

    /** 校验远程引用后替换字段；空值显式清除，不写任何跨域状态。 */
    private void apply(Portfolio portfolio, PortfolioSaveRequest request) {
        List<MarketAssetType> types = "STRATEGY".equals(request.portfolioType())
            ? List.of(MarketAssetType.STOCK) : assets.validate(request.assetTypes());
        PortfolioView.Benchmark benchmark = benchmarks.resolve(request.benchmark());
        portfolio.setName(request.name().trim());
        portfolio.setDescription(request.description());
        portfolio.setAssetTypes(types.stream().map(Enum::name).collect(Collectors.joining(",")));
        portfolio.setBenchmarkCode(benchmark == null ? null : benchmark.targetCode());
        portfolio.setBenchmarkName(benchmark == null ? null : benchmark.targetName());
    }

    /** 捕获数据库最终唯一冲突，不依靠先查后插防并发。 */
    private void insert(Portfolio portfolio) {
        try {
            mapper.insert(portfolio);
        } catch (DuplicateKeyException conflict) {
            throw new BusinessException(40901, "组合编码已存在，请查询已有主档或更换编码");
        }
    }

    /** 持锁后再比较版本，迟到编辑不能覆盖已归档或较新基础信息。 */
    private Portfolio locked(String id, Long version) {
        Portfolio portfolio = require(mapper.lockById(id));
        if (version == null || version < 1 || !version.equals(portfolio.getVersion())) {
            throw new BusinessException(40902, "组合已变更，请重新加载后操作");
        }
        return portfolio;
    }

    /** 生命周期与来源/类型共同守卫，后续新状态默认不开放编辑。 */
    private void editable(Portfolio portfolio) {
        if (!operations(portfolio).canEdit()) {
            throw new BusinessException(40903, "当前组合状态不允许修改、归档或删除");
        }
    }

    /** 条件更新作为锁外误用的第二层保护，响应版本与真实存储一致。 */
    private void replace(Portfolio portfolio) {
        portfolio.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
        if (mapper.replace(portfolio) != 1) {
            throw new BusinessException(40902, "组合已变更，请重新加载后操作");
        }
        portfolio.setVersion(portfolio.getVersion() + 1);
    }

    /** 不存在与非法生命周期分别报告。 */
    private Portfolio require(Portfolio portfolio) {
        if (portfolio == null) {
            throw new BusinessException(40401, "组合不存在");
        }
        return portfolio;
    }

    /** Strategy drafts allow basic maintenance only; manual allocation has a separate server guard. */
    private PortfolioView.Operations operations(Portfolio portfolio) {
        boolean custom = "CUSTOM".equals(portfolio.getPortfolioType());
        boolean strategy = "STRATEGY".equals(portfolio.getPortfolioType());
        boolean own = (custom || strategy) && "INDEPENDENT".equals(portfolio.getSource());
        boolean draft = own && "DRAFT".equals(portfolio.getStatus());
        boolean mutable = draft || own && "PUBLISHED".equals(portfolio.getStatus());
        return new PortfolioView.Operations(mutable, custom && "INDEPENDENT".equals(portfolio.getSource()),
            mutable, draft && portfolio.getFixedAssetType() == null && strategyBindings.selectById(portfolio.getId()) == null);
    }

    /** 摘要只取最近有效原快照；失败及初始1.0均不伪装成功估值。 */
    private PortfolioView view(Portfolio portfolio) {
        List<MarketAssetType> types = types(portfolio);
        List<PortfolioDraftMember> rows = members.selectByPortfolio(portfolio.getId());
        PortfolioView.Benchmark benchmark = portfolio.getBenchmarkCode() == null ? null
            : new PortfolioView.Benchmark(MarketAssetType.INDEX, portfolio.getBenchmarkCode(), portfolio.getBenchmarkName());
        com.exchange.platform.research.entity.PortfolioSnapshot latest = snapshots.latest(portfolio.getId());
        return new PortfolioView(portfolio.getId(), portfolio.getCode(), portfolio.getName(), portfolio.getDescription(),
            portfolio.getPortfolioType(), portfolio.getSource(), types, calculationProperty(rows, portfolio.getFixedAssetType() == null ? types
                : List.of(MarketAssetType.valueOf(portfolio.getFixedAssetType()))),
            benchmark, portfolio.getStatus(), portfolio.getVersion(), portfolio.getFixedAssetType(), rows.size(),
            latest == null ? null : latest.getTradeDate(), latest == null ? null : latest.getNetValue(),
            latest == null ? null : latest.getDailyReturn(), latest == null ? "净值尚未生成" : null, operations(portfolio),
            portfolio.getStrategyId(), portfolio.getStrategyVersion(), portfolio.getStrategyVersionId(),
            portfolio.getCreatedAt().toInstant(ZoneOffset.UTC), portfolio.getUpdatedAt().toInstant(ZoneOffset.UTC), null);
    }

    private PortfolioDraftView evaluate(Portfolio portfolio) {
        List<PortfolioDraftView.Member> rows = members.selectByPortfolio(portfolio.getId()).stream()
            .map(member -> new PortfolioDraftView.Member(MarketAssetType.valueOf(member.getAssetType()),
                member.getAssetCode(), member.getAssetName(), member.getWeightRatio().movePointRight(2).toPlainString(), member.getOrderIndex())).toList();
        MarketAssetType type = rows.isEmpty() ? (portfolio.getFixedAssetType() != null
            ? MarketAssetType.valueOf(portfolio.getFixedAssetType()) : types(portfolio).isEmpty() ? null : types(portfolio).get(0))
            : rows.get(0).assetType();
        return weights.evaluate(portfolio.getVersion(), rows, type);
    }

    /** 未限定类别时由首成员推导属性，不篡改用户的类别限制。 */
    private String calculationProperty(List<PortfolioDraftMember> rows, List<MarketAssetType> declaredTypes) {
        return assets.calculationProperty(!declaredTypes.isEmpty() || rows.isEmpty() ? declaredTypes
            : List.of(MarketAssetType.valueOf(rows.get(0).getAssetType())));
    }

    /** 持久化类别使用规范枚举值，空字符串表示不限定。 */
    private List<MarketAssetType> types(Portfolio portfolio) {
        return portfolio.getAssetTypes().isEmpty() ? List.of()
            : Arrays.stream(portfolio.getAssetTypes().split(",")).map(MarketAssetType::valueOf).toList();
    }

    /** 编码大小写规范化，主键身份与编码分开。 */
    private String normalizedCode(String code) {
        if (code == null || !code.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new BusinessException(40001, "编码仅允许1至64位字母、数字、下划线和连字符");
        }
        return code.toUpperCase(Locale.ROOT);
    }

    /** 允许尚无对象的正式类型/来源筛选，但拒绝未定义值。 */
    private void validateFilter(String value, Set<String> allowed, String label) {
        if (value != null && !value.isBlank() && !allowed.contains(value)) {
            throw new BusinessException(40001, label + "不合法");
        }
    }
}
