package com.exchange.platform.research.service;

import com.exchange.platform.research.api.response.AccountPortfolioView;

import java.util.List;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.PortfolioCopyRequest;
import com.exchange.platform.research.api.request.PortfolioSaveRequest;
import com.exchange.platform.research.api.response.PortfolioAssetCapabilityView;
import com.exchange.platform.research.api.response.PortfolioView;
import com.exchange.platform.research.api.response.PortfolioDraftView;
import com.exchange.platform.research.api.request.PortfolioDraftRequest;

/** 统一组合查询及独立组合事务入口。 */
public interface PortfolioService {
    /** H所属只读当前资产及持仓投影，不触发估值或账务。 */
    AccountPortfolioView.Detail account(String id, int pageNo, int pageSize);

    /** 仅汇总所选日期的H日常账户原值，不触发日终或收益生成。 */
    com.exchange.platform.research.api.response.DailyAccountSummaryView summarizeAccounts(
        java.util.List<String> accountIds, java.time.LocalDate tradeDate);

    /** 返回本期组合能力。 */
    List<PortfolioAssetCapabilityView> capabilities();

    /** 有界分页，类型/来源只过滤真实数据。 */
    PageResult<PortfolioView> page(String keyword, String portfolioType, String source,
            MarketAssetType assetType, String status, int pageNo, int pageSize);

    /** 按稳定身份查询。 */
    PortfolioView get(String id);
    /** Reads the bound original without re-admission or executing an event. */
    com.exchange.platform.research.api.response.PortfolioStrategyView strategy(String id);

    /** 生成新身份；相同编码重试返回冲突。 */
    PortfolioView create(PortfolioSaveRequest request);

    /** 版本匹配时完整替换可编辑字段。 */
    PortfolioView update(String id, PortfolioSaveRequest request);

    /** 复制主档及当前草稿成员为新草稿，不复制历史。 */
    PortfolioView copy(String id, PortfolioCopyRequest request);

    /** 归档草稿后保留身份，不允许再编辑或删除。 */
    PortfolioView archive(String id, long version);

    /** 删除未发布且未归档的主档及草稿成员。 */
    void delete(String id, long version);

    /** 读取当前编辑草稿，不混入已生效配置。 */
    PortfolioDraftView draft(String id);

    /** 原子替换全部草稿成员、排序和权重。 */
    PortfolioDraftView saveDraft(String id, PortfolioDraftRequest request);

    /** 按当前顺序平均分配并由末项吸收精确尾差。 */
    List<String> equalWeightDraft(String id, long version, int memberCount);

    /** 对当前草稿执行完整提交前规则校验，不发布配置。 */
    PortfolioDraftView validateDraft(String id, long version);
}
