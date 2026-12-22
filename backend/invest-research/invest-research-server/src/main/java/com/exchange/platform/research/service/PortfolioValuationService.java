package com.exchange.platform.research.service;

import com.exchange.platform.research.api.request.PortfolioValuationRequest;
import com.exchange.platform.research.api.response.PortfolioSnapshotView;
import com.exchange.platform.research.api.response.PortfolioValuationRunView;
import com.exchange.platform.research.api.response.PortfolioValuationStateView;

/** 顺序日级计算和原快照查询；无策略/账户依赖。 */
public interface PortfolioValuationService {
    /** 按交易日逐日补算；显式修订只作用指定日期并使后继失效。 */
    PortfolioValuationRunView calculate(String id, PortfolioValuationRequest request);

    /** 有界原结果分页，不读取最新市场数据。 */
    PortfolioValuationStateView state(String id, int pageNo, int pageSize);

    /** 按稳定快照ID回看，包括已经失效的原修订。 */
    PortfolioSnapshotView get(String id, String snapshotId);
}
