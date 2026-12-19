package com.exchange.platform.research.service.impl;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.exchange.platform.analytics.api.response.InvestmentScopeView;
import com.exchange.platform.analytics.client.InvestmentScopeClient;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.research.api.request.AssetAllocationRequest;
import com.exchange.platform.research.api.response.AssetAllocationView;
import com.exchange.platform.research.entity.AssetAllocation;
import com.exchange.platform.research.entity.Portfolio;
import com.exchange.platform.research.mapper.AssetAllocationMapper;
import com.exchange.platform.research.mapper.PortfolioMapper;
import com.exchange.platform.research.service.AssetAllocationService;
import com.exchange.platform.research.service.support.AssetAllocationValidator;

/** 当前配置编排；远程只读完成后加本地主档锁，保证启停/CAS和配置写入原子。 */
@Service
public class AssetAllocationServiceImpl implements AssetAllocationService {
    private final AssetAllocationMapper allocations;
    private final PortfolioMapper portfolios;
    private final InvestmentScopeClient scopes;
    private final AssetAllocationValidator validator;
    private final ObjectMapper json;

    /** 注入当前配置持久化、公开范围客户端和静态规则组件。 */
    public AssetAllocationServiceImpl(AssetAllocationMapper allocations, PortfolioMapper portfolios,
            InvestmentScopeClient scopes, AssetAllocationValidator validator, ObjectMapper json) {
        this.allocations = allocations;
        this.portfolios = portfolios;
        this.scopes = scopes;
        this.validator = validator;
        this.json = json;
    }

    /** 回看保存时证据，不调用当前主数据，停用后仍可查询。 */
    @Override
    public AssetAllocationView get(long id) {
        require(id);
        AssetAllocation value = allocations.selectById(id);
        if (value == null) {
            return null;
        }
        try {
            return new AssetAllocationView(id, value.getRevision(),
                    json.readValue(value.getConfigurationJson(), AssetAllocationRequest.class),
                    json.readValue(value.getResolvedScopeJson(), InvestmentScopeView.class), value.getUpdatedAt());
        } catch (JsonProcessingException failure) {
            throw new BusinessException(44504, "已保存资产配置无法读取");
        }
    }

    /** 无写副作用的当前校验；结果不是可直接确认的目标或保存凭证。 */
    @Override
    public AssetAllocationView validate(long id, AssetAllocationRequest request) {
        enabled(require(id));
        InvestmentScopeView resolved = resolve(request);
        validator.validate(request, resolved);
        return new AssetAllocationView(id, request.revision(), request, resolved, null);
    }

    /** 远程验证后重新锁定和复核主档，再以CAS整体提交配置与证据。 */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AssetAllocationView save(long id, AssetAllocationRequest request) {
        Portfolio original = require(id);
        enabled(original);
        InvestmentScopeView resolved = resolve(request);
        validator.validate(request, resolved);

        // 远程调用不持有主档行锁；返回后主档世代变化则拒绝，避免覆盖启停或其他编辑。
        Long revision = allocations.lockPortfolio(id);
        if (revision == null || !revision.equals(original.getRevision())) {
            throw conflict();
        }
        AssetAllocation existing = allocations.selectById(id);
        long expected = existing == null ? 0 : existing.getRevision();
        if (request.revision() != expected) {
            throw conflict();
        }
        AssetAllocation value = new AssetAllocation();
        value.setPortfolioId(id);
        value.setRevision(expected + 1);
        try {
            value.setConfigurationJson(json.writeValueAsString(request));
            value.setResolvedScopeJson(json.writeValueAsString(resolved));
        } catch (JsonProcessingException failure) {
            throw new BusinessException(44504, "资产配置序列化失败");
        }
        if (existing == null) {
            allocations.insert(value);
        } else if (allocations.replace(value, expected) != 1) {
            throw conflict();
        }
        return get(id);
    }

    /** 下游失败不能当作空范围成功，也不让调用方提供的成员作为可信数据。 */
    private InvestmentScopeView resolve(AssetAllocationRequest request) {
        try {
            ApiResponse<InvestmentScopeView> response = scopes.resolve(request.scope());
            if (response == null || response.code() != 0 || response.data() == null) {
                throw new BusinessException(44503, response == null ? "候选范围服务不可用" : response.message());
            }
            return response.data();
        } catch (BusinessException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new BusinessException(44503, "候选范围读取失败，请核对发布身份、来源及服务状态");
        }
    }

    /** 检查所属组合身份，避免孤立配置。 */
    private Portfolio require(long id) {
        Portfolio portfolio = portfolios.selectById(id);
        if (portfolio == null) {
            throw new BusinessException(44004, "组合不存在");
        }
        return portfolio;
    }

    /** 停用组合保留当前配置，但不能维护配置。 */
    private void enabled(Portfolio portfolio) {
        if (!"ENABLED".equals(portfolio.getStatus()) || !"RESEARCH".equals(portfolio.getCategory())) {
            throw new BusinessException(44023, "仅启用的研究组合可维护资产配置");
        }
    }

    /** 独立于主档revision的配置并发冲突。 */
    private BusinessException conflict() {
        return new BusinessException(44901, "组合或资产配置已变化，请刷新后重试");
    }
}
