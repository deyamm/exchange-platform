package com.exchange.platform.research.service.impl;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.api.request.PortfolioBuildRequest;
import com.exchange.platform.research.api.response.*;
import com.exchange.platform.research.entity.*;
import com.exchange.platform.research.mapper.*;
import com.exchange.platform.research.service.AssetAllocationService;
import com.exchange.platform.research.service.PortfolioBuildService;
import com.exchange.platform.research.service.support.PortfolioWeightAdapter;

/** 手工构建编排；远程计算只读，所有确认写入均在研究域本地事务。 */
@Service
public class PortfolioBuildServiceImpl implements PortfolioBuildService {
    private final PortfolioMapper portfolios;
    private final AssetAllocationMapper allocations;
    private final PortfolioBuildMapper builds;
    private final AssetAllocationService allocationService;
    private final PortfolioWeightAdapter weights;
    private final ObjectMapper json;
    private final long ttlSeconds;

    /** 注入现有配置/计算能力，预览有效期默认15分钟。 */
    public PortfolioBuildServiceImpl(PortfolioMapper portfolios, AssetAllocationMapper allocations,
            PortfolioBuildMapper builds, AssetAllocationService allocationService,
            PortfolioWeightAdapter weights, ObjectMapper json,
            @Value("${portfolio.build.preview-ttl-seconds:900}") long ttlSeconds) {
        this.portfolios = portfolios;
        this.allocations = allocations;
        this.builds = builds;
        this.allocationService = allocationService;
        this.weights = weights;
        this.json = json;
        if (ttlSeconds < 1 || ttlSeconds > 86400) {
            throw new IllegalArgumentException("预览有效期须为1～86400秒");
        }
        this.ttlSeconds = ttlSeconds;
    }

    /** 当前完整范围重新解析后实际调用Python；锁前不产生业务写入。 */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PortfolioBuildPreviewView preview(long id, PortfolioBuildRequest request) {
        Portfolio original = require(portfolios.selectById(id));
        enabled(original);
        AssetAllocationView saved = allocationService.get(id);
        if (saved == null) {
            throw new BusinessException(44601, "请先保存资产配置");
        }
        if (request.allocationRevision() != saved.revision()) {
            throw conflict();
        }
        AssetAllocationView current = allocationService.validate(id, saved.configuration());
        JsonNode calculation = weights.calculate(request, saved.configuration(), current.resolvedScope());

        Portfolio locked = require(builds.lockPortfolio(id));
        enabled(locked);
        AssetAllocation config = allocations.selectById(id);
        if (!locked.getRevision().equals(original.getRevision())
                || !locked.getTargetGeneration().equals(original.getTargetGeneration())
                || config == null || !config.getRevision().equals(saved.revision())) {
            throw conflict();
        }
        PortfolioBuildPreview value = new PortfolioBuildPreview();
        value.setId(UUID.randomUUID().toString());
        value.setPortfolioId(id);
        value.setMasterRevision(locked.getRevision());
        value.setAllocationRevision(saved.revision());
        value.setBaseTargetGeneration(locked.getTargetGeneration());
        value.setMasterJson(write(locked));
        value.setAllocationJson(write(saved.configuration()));
        value.setScopeJson(write(current.resolvedScope()));
        value.setBuildJson(write(request));
        value.setCalculationJson(write(calculation));
        value.setCreatedAt(now());
        value.setExpiresAt(value.getCreatedAt().plusSeconds(ttlSeconds));
        builds.insertPreview(value);
        return view(value);
    }

    /** 原预览回看不依赖当前主数据、配置、缓存或Python服务。 */
    @Override
    public PortfolioBuildPreviewView getPreview(long id, String previewId) {
        require(portfolios.selectById(id));
        return view(requirePreview(id, previewId));
    }

    /** 主档锁覆盖幂等检查、所有世代复核、版本新增及当前引用更新。 */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public PortfolioBuildConfirmationView confirm(long id, String previewId) {
        Portfolio portfolio = require(builds.lockPortfolio(id));
        PortfolioTargetSnapshot prior = builds.confirmed(id, previewId);
        if (prior != null) {
            return receipt(prior);
        }
        enabled(portfolio);
        PortfolioBuildPreview preview = requirePreview(id, previewId);
        AssetAllocation config = allocations.selectById(id);
        if (!preview.getExpiresAt().isAfter(now())) {
            throw new BusinessException(44602, "预览已过期，请重新预览");
        }
        if (!preview.getMasterRevision().equals(portfolio.getRevision())
                || !preview.getBaseTargetGeneration().equals(portfolio.getTargetGeneration())
                || config == null || !preview.getAllocationRevision().equals(config.getRevision())) {
            throw conflict();
        }
        JsonNode calculation = read(preview.getCalculationJson());
        if (!"SUCCESS".equals(calculation.path("result").path("status").asText())) {
            throw new BusinessException(44605, "预览未通过全部检查，不能确认");
        }

        PortfolioConfigVersion asset = version(id, preview.getAllocationJson(), preview.getScopeJson());
        builds.insertAssetVersion(asset);
        PortfolioConfigVersion build = version(id, preview.getBuildJson(), preview.getCalculationJson());
        builds.insertBuildVersion(build);
        PortfolioTargetSnapshot target = new PortfolioTargetSnapshot();
        target.setPortfolioId(id);
        target.setPreviewId(preview.getId());
        target.setAssetConfigVersion(asset.getId());
        target.setBuildConfigVersion(build.getId());
        target.setGeneration(portfolio.getTargetGeneration() + 1);
        target.setMasterJson(preview.getMasterJson());
        target.setCalculationJson(preview.getCalculationJson());
        target.setConfirmedAt(now());
        builds.insertTarget(target);
        if (builds.advance(id, portfolio.getTargetGeneration(), asset.getId(), target.getId()) != 1) {
            throw conflict();
        }
        return receipt(target);
    }

    /** 版本对象只进入INSERT，业务路径没有同号覆盖方法。 */
    private PortfolioConfigVersion version(long id, String configuration, String evidence) {
        PortfolioConfigVersion value = new PortfolioConfigVersion();
        value.setPortfolioId(id);
        value.setConfigurationJson(configuration);
        value.setEvidenceJson(evidence);
        return value;
    }

    /** 不泄露其他组合的预览。 */
    private PortfolioBuildPreview requirePreview(long id, String previewId) {
        PortfolioBuildPreview value = builds.preview(id, previewId);
        if (value == null) {
            throw new BusinessException(44606, "预览不存在");
        }
        return value;
    }

    /** 主档不存在明确拒绝。 */
    private Portfolio require(Portfolio value) {
        if (value == null) {
            throw new BusinessException(44004, "组合不存在");
        }
        return value;
    }

    /** 仅启用研究模式能产生新的预览和确认。 */
    private void enabled(Portfolio value) {
        if (!"RESEARCH".equals(value.getCategory()) || !"ENABLED".equals(value.getStatus())) {
            throw new BusinessException(44023, "仅启用的研究组合可构建目标");
        }
    }

    /** 同一预览始终返回原记录。 */
    private PortfolioBuildPreviewView view(PortfolioBuildPreview value) {
        return new PortfolioBuildPreviewView(value.getId(), value.getPortfolioId(), value.getAllocationRevision(),
                value.getMasterRevision(), value.getBaseTargetGeneration(), value.getCreatedAt(), value.getExpiresAt(),
                json.convertValue(read(value.getScopeJson()),
                        com.exchange.platform.analytics.api.response.InvestmentScopeView.class),
                json.convertValue(read(value.getCalculationJson()),
                        new TypeReference<java.util.Map<String, Object>>() { }));
    }

    /** 最小确认回执不扩展为G5历史查询。 */
    private PortfolioBuildConfirmationView receipt(PortfolioTargetSnapshot target) {
        return new PortfolioBuildConfirmationView(target.getId(), target.getPreviewId(), target.getPortfolioId(),
                target.getAssetConfigVersion(), target.getBuildConfigVersion(), target.getGeneration(),
                target.getConfirmedAt());
    }

    /** 序列化失败中断事务，不保存不完整证据。 */
    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new BusinessException(44604, "组合构建证据无法保存");
        }
    }

    /** 已保存证据损坏时不能回退到最新数据。 */
    private JsonNode read(String value) {
        try {
            return json.readTree(value);
        } catch (JsonProcessingException failure) {
            throw new BusinessException(44604, "组合构建证据无法读取");
        }
    }

    /** 所有预览有效期采用项目业务时区。 */
    private LocalDateTime now() {
        // 与DATETIME(6)一致，首次响应与落库后幂等回执必须逐字段相同。
        return LocalDateTime.now(ZoneId.of("Asia/Shanghai")).truncatedTo(ChronoUnit.MICROS);
    }

    /** 三种独立世代任一变化均须重新预览。 */
    private BusinessException conflict() {
        return new BusinessException(44901, "主档、资产配置或当前目标已变化，请重新预览");
    }
}
