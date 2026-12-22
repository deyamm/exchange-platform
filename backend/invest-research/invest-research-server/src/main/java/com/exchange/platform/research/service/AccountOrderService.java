package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.AccountOrderRequest;
import com.exchange.platform.research.api.response.AccountOrderPreviewView;
import com.exchange.platform.research.api.response.AccountOrderView;
import com.exchange.platform.research.api.response.AccountPositionView;
import com.exchange.platform.research.api.response.AccountCorporateActionView;

/** H-03/H-05日级委托与实际持仓业务。 */
public interface AccountOrderService {
    AccountOrderPreviewView preview(String accountId, AccountOrderRequest request);
    AccountOrderView submit(String accountId, AccountOrderRequest request);
    AccountOrderView cancel(String accountId, String eventId);
    PageResult<AccountOrderView> orders(String accountId, int pageNo, int pageSize);
    PageResult<AccountPositionView> positions(String accountId, int pageNo, int pageSize);
    PageResult<AccountCorporateActionView> corporateActions(String accountId, int pageNo, int pageSize);
    /** 事务内补齐本户已到期权益与委托，供资金流前使用。 */
    void synchronize(String accountId);
    int processDueOrders();
}
