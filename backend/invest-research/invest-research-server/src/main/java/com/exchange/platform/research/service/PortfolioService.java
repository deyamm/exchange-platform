package com.exchange.platform.research.service;

import java.util.List;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.PortfolioCopyRequest;
import com.exchange.platform.research.api.request.PortfolioSaveRequest;
import com.exchange.platform.research.api.response.PortfolioAssetCapabilityView;
import com.exchange.platform.research.api.response.PortfolioView;

/** 独立自定义主档的查询及事务入口。 */
public interface PortfolioService {
    /** 返回本期组合能力。 */
    List<PortfolioAssetCapabilityView> capabilities();

    /** 有界分页，类型/来源只过滤真实数据。 */
    PageResult<PortfolioView> page(String keyword, String portfolioType, String source,
            MarketAssetType assetType, String status, int pageNo, int pageSize);

    /** 按稳定身份查询。 */
    PortfolioView get(String id);

    /** 生成新身份；相同编码重试返回冲突。 */
    PortfolioView create(PortfolioSaveRequest request);

    /** 版本匹配时完整替换可编辑字段。 */
    PortfolioView update(String id, PortfolioSaveRequest request);

    /** 复制空主档为新草稿，不复制历史。 */
    PortfolioView copy(String id, PortfolioCopyRequest request);

    /** 归档草稿后保留身份，不允许再编辑或删除。 */
    PortfolioView archive(String id, long version);

    /** 删除未发布且未归档的空主档。 */
    void delete(String id, long version);
}
