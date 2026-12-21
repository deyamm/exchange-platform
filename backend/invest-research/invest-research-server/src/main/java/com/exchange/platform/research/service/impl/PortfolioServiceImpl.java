package com.exchange.platform.research.service.impl;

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
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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

/** P主档应用事务；不依赖账户、策略、成员或估值服务。 */
@Service
@Transactional(readOnly = true)
public class PortfolioServiceImpl implements PortfolioService {
    private final PortfolioMapper mapper;
    private final PortfolioAssetPolicy assets;
    private final PortfolioBenchmarkResolver benchmarks;

    /** 只注入本域持久化与已存在的只读外部适配。 */
    public PortfolioServiceImpl(PortfolioMapper mapper, PortfolioAssetPolicy assets,
            PortfolioBenchmarkResolver benchmarks) {
        this.mapper = mapper;
        this.assets = assets;
        this.benchmarks = benchmarks;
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
        validateFilter(status, Set.of("DRAFT", "ARCHIVED"), "主档状态");
        QueryWrapper<Portfolio> query = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            query.and(group -> group.like("name", keyword.trim()).or().like("code", keyword.trim()));
        }
        query.eq(portfolioType != null && !portfolioType.isBlank(), "portfolio_type", portfolioType)
            .eq(source != null && !source.isBlank(), "source", source)
            .eq(status != null && !status.isBlank(), "status", status);
        if (assetType != null) {
            query.apply("FIND_IN_SET({0}, asset_types) > 0", assetType.name());
        }
        query.orderByDesc("created_at", "id");
        Page<Portfolio> page = mapper.selectPage(new Page<>(pageNo, pageSize), query);
        return new PageResult<>(pageNo, pageSize, page.getTotal(), page.getRecords().stream().map(this::view).toList());
    }

    /** {@inheritDoc} */
    @Override
    public PortfolioView get(String id) {
        return view(require(mapper.selectById(id)));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PortfolioView create(PortfolioSaveRequest request) {
        validateInput(request);
        Portfolio portfolio = fresh(request.code(), request.name());
        apply(portfolio, request);
        insert(portfolio);
        return view(portfolio);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PortfolioView update(String id, PortfolioSaveRequest request) {
        validateInput(request);
        Portfolio portfolio = locked(id, request.version());
        editable(portfolio);
        if (!portfolio.getCode().equals(normalizedCode(request.code()))) {
            throw new BusinessException(40001, "组合编码创建后不可更改");
        }
        apply(portfolio, request);
        replace(portfolio);
        return view(portfolio);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PortfolioView copy(String id, PortfolioCopyRequest request) {
        Portfolio source = locked(id, request.version());
        Portfolio portfolio = fresh(request.code(), request.name());
        PortfolioSaveRequest.Benchmark benchmark = source.getBenchmarkCode() == null ? null
            : new PortfolioSaveRequest.Benchmark(MarketAssetType.INDEX, source.getBenchmarkCode());
        PortfolioSaveRequest input = new PortfolioSaveRequest(request.code(), request.name(),
            source.getDescription(), types(source), benchmark, null, "CUSTOM", "INDEPENDENT");
        validateInput(input);
        apply(portfolio, input);
        insert(portfolio);
        return view(portfolio);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public PortfolioView archive(String id, long version) {
        Portfolio portfolio = locked(id, version);
        editable(portfolio);
        portfolio.setStatus("ARCHIVED");
        replace(portfolio);
        return view(portfolio);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public void delete(String id, long version) {
        Portfolio portfolio = locked(id, version);
        editable(portfolio);
        // 当前只有空主档；G2/G3接入时须在同一锁/事务补成员清理及发布引用守卫。
        mapper.deleteById(portfolio.getId());
    }

    /** 主档基础校验对所有调用方生效，不能仅依赖HTTP Bean Validation。 */
    private void validateInput(PortfolioSaveRequest request) {
        normalizedCode(request.code());
        if (request.name() == null || request.name().isBlank() || request.name().length() > 100
                || request.description() != null && request.description().length() > 1000) {
            throw new BusinessException(40001, "名称必填且不超过100字符，说明不超过1000字符");
        }
        if (request.portfolioType() != null && !"CUSTOM".equals(request.portfolioType())
                || request.source() != null && !"INDEPENDENT".equals(request.source())) {
            throw new BusinessException(40001, "当前仅可创建和维护独立自定义组合");
        }
        assets.validate(request.assetTypes());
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
        List<MarketAssetType> types = assets.validate(request.assetTypes());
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

    /** 本期只有独立自定义主档，其他业务来源不自动获得操作权限。 */
    private PortfolioView.Operations operations(Portfolio portfolio) {
        boolean own = "CUSTOM".equals(portfolio.getPortfolioType()) && "INDEPENDENT".equals(portfolio.getSource());
        boolean draft = own && "DRAFT".equals(portfolio.getStatus());
        return new PortfolioView.Operations(draft, own, draft, draft);
    }

    /** 只映射当前真实事实；成员和净值补接由后续使用方任务负责。 */
    private PortfolioView view(Portfolio portfolio) {
        List<MarketAssetType> types = types(portfolio);
        PortfolioView.Benchmark benchmark = portfolio.getBenchmarkCode() == null ? null
            : new PortfolioView.Benchmark(MarketAssetType.INDEX, portfolio.getBenchmarkCode(), portfolio.getBenchmarkName());
        return new PortfolioView(portfolio.getId(), portfolio.getCode(), portfolio.getName(), portfolio.getDescription(),
            portfolio.getPortfolioType(), portfolio.getSource(), types, assets.calculationProperty(types),
            benchmark, portfolio.getStatus(), portfolio.getVersion(), 0, null, null, null,
            "尚无已发布配置和成功估值记录", operations(portfolio),
            portfolio.getCreatedAt().toInstant(ZoneOffset.UTC), portfolio.getUpdatedAt().toInstant(ZoneOffset.UTC));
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
