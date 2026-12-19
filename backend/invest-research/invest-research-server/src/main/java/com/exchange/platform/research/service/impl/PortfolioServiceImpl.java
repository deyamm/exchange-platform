package com.exchange.platform.research.service.impl;

import java.util.Set;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.PortfolioSaveRequest;
import com.exchange.platform.research.api.request.PortfolioStatusRequest;
import com.exchange.platform.research.api.response.PortfolioView;
import com.exchange.platform.research.api.response.PortfolioView.BenchmarkView;
import com.exchange.platform.research.converter.PortfolioConverter;
import com.exchange.platform.research.entity.Portfolio;
import com.exchange.platform.research.mapper.PortfolioMapper;
import com.exchange.platform.research.service.PortfolioService;
import com.exchange.platform.research.service.support.PortfolioBenchmarkResolver;

/**
 * 研究组合主档实现，负责业务校验、本地事务及共享 revision 的并发保护。
 */
@Service
public class PortfolioServiceImpl implements PortfolioService {

    private final PortfolioMapper mapper;
    private final PortfolioBenchmarkResolver benchmarks;

    /**
     * 注入本域持久化入口和只读基准解析组件。
     */
    public PortfolioServiceImpl(PortfolioMapper mapper, PortfolioBenchmarkResolver benchmarks) {
        this.mapper = mapper;
        this.benchmarks = benchmarks;
    }

    /**
     * 校验筛选条件并按主键分页，避免依赖数据库的默认行序。
     */
    @Override
    public PageResult<PortfolioView> list(String keyword, String category, String status, int pageNo, int pageSize) {
        if (StringUtils.hasText(category)
                && !Set.of("RESEARCH", "STRATEGY_MODEL", "SIMULATED_INVESTMENT").contains(category)) {
            throw new BusinessException(44001, "未知组合分类");
        }
        if (StringUtils.hasText(status) && !Set.of("ENABLED", "DISABLED").contains(status)) {
            throw new BusinessException(44001, "未知组合状态");
        }
        if (pageNo < 1 || pageSize < 1 || pageSize > 200) {
            throw new BusinessException(44001, "页码或每页条数无效（每页1～200条）");
        }

        LambdaQueryWrapper<Portfolio> query = new LambdaQueryWrapper<Portfolio>()
                .eq(StringUtils.hasText(category), Portfolio::getCategory, category)
                .eq(StringUtils.hasText(status), Portfolio::getStatus, status);
        if (StringUtils.hasText(keyword)) {
            query.and(q -> q.like(Portfolio::getPortfolioCode, keyword.trim())
                    .or()
                    .like(Portfolio::getPortfolioName, keyword.trim()));
        }
        query.orderByAsc(Portfolio::getId);

        Page<Portfolio> page = mapper.selectPage(new Page<>(pageNo, pageSize), query);
        return new PageResult<>(
                pageNo,
                pageSize,
                page.getTotal(),
                page.getRecords().stream().map(PortfolioConverter::toView).toList());
    }

    /**
     * 读取本地保存的主档，不以最新主数据覆盖已保存的基准名称。
     */
    @Override
    public PortfolioView get(long id) {
        return PortfolioConverter.toView(require(id));
    }

    /**
     * 创建研究主档；唯一编码冲突转为业务错误，不将重复创建视为更新。
     */
    @Override
    @Transactional
    public PortfolioView create(PortfolioSaveRequest request) {
        researchOnly(request.category());
        if (request.revision() != null) {
            throw new BusinessException(44001, "新建组合不接受并发控制号");
        }

        Portfolio p = new Portfolio();
        p.setPortfolioCode(request.portfolioCode());
        p.setCategory(request.category());
        p.setStatus("ENABLED");
        p.setRevision(0L);
        apply(p, request);

        // 由数据库唯一键处理并发创建，避免查后插产生重复身份。
        try {
            mapper.insert(p);
        } catch (DuplicateKeyException failure) {
            throw new BusinessException(44902, "组合编码已存在，请使用其他编码");
        }
        return get(p.getId());
    }

    /**
     * 保持编码稳定，以数据库 CAS 阻止覆盖其他编辑或启停操作。
     */
    @Override
    @Transactional
    public PortfolioView update(long id, PortfolioSaveRequest request) {
        Portfolio p = require(id);
        researchOnly(request.category());
        if (!p.getPortfolioCode().equals(request.portfolioCode())) {
            throw new BusinessException(44001, "创建后组合编码不可修改");
        }
        if (request.revision() == null || !request.revision().equals(p.getRevision())) {
            throw conflict();
        }

        apply(p, request);
        if (mapper.updateDetails(p) != 1) {
            throw conflict();
        }
        return get(id);
    }

    /**
     * 启停与属性编辑使用同一 revision，停用不删除任何主档记录。
     */
    @Override
    @Transactional
    public PortfolioView changeStatus(long id, PortfolioStatusRequest request) {
        Portfolio p = require(id);
        if (!request.revision().equals(p.getRevision())) {
            throw conflict();
        }
        if (mapper.updateStatus(id, request.status(), request.revision()) != 1) {
            throw conflict();
        }
        return get(id);
    }

    /**
     * 读取必需主档，将缺失记录转换为统一业务错误。
     */
    private Portfolio require(long id) {
        Portfolio p = mapper.selectById(id);
        if (p == null) {
            throw new BusinessException(44004, "组合不存在");
        }
        return p;
    }

    /**
     * 完整替换可编辑字段，可选字段的空值表示清空。
     */
    private void apply(Portfolio p, PortfolioSaveRequest request) {
        // 远程只读校验失败时尚未写库；清空基准不依赖远程服务。
        BenchmarkView benchmark = benchmarks.resolve(text(request.benchmarkCode()));
        p.setPortfolioName(request.portfolioName().trim());
        p.setDescription(text(request.description()));
        p.setInvestmentObjective(text(request.investmentObjective()));
        p.setBenchmarkCode(benchmark == null ? null : benchmark.targetCode());
        p.setBenchmarkName(benchmark == null ? null : benchmark.targetName());
    }

    /**
     * 统一可选文本的空白及 null 语义。
     */
    private static String text(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /**
     * 在策略和专属账户关联尚未具备时，仅开放研究模式。
     */
    private static void researchOnly(String category) {
        if (!"RESEARCH".equals(category)) {
            throw new BusinessException(44002, "当前支持研究组合；策略模型及模拟投资组合需先具备策略或专属账户关联");
        }
    }

    /**
     * 统一编辑和启停的并发冲突提示。
     */
    private static BusinessException conflict() {
        return new BusinessException(44901, "组合已被更新，请刷新后重试");
    }
}
