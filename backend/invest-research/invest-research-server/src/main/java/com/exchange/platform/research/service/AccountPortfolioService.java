package com.exchange.platform.research.service;

import com.exchange.platform.research.api.response.AccountPortfolioView;
import com.exchange.platform.common.core.enums.MarketAssetType;
import java.util.List;

/** H拥有原事实及个人归属，P仅消费此有界只读接口。 */
public interface AccountPortfolioService {
    /** 当前服务器owner下DAILY来源的准确数量；历史账户不参与。 */
    long count(String keyword, String type, MarketAssetType assetType, String status);

    /** 同一过滤及created_at/id倒序的有界切片，不遍历全部账户。 */
    List<AccountPortfolioView> slice(String keyword, String type, MarketAssetType assetType,
        String status, long offset, int limit);

    /** 只读原摘要；原快照失效不替换成旧有效日。 */
    AccountPortfolioView get(String accountId);

    /** 当前持仓和成本分页，原估值按修订复核，缺失不填零。 */
    AccountPortfolioView.Detail detail(String accountId, int pageNo, int pageSize);
}
