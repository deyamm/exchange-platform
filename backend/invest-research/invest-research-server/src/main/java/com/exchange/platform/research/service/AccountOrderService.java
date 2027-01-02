package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.AccountOrderRequest;
import com.exchange.platform.research.api.response.AccountCorporateActionView;
import com.exchange.platform.research.api.response.AccountOrderPreviewView;
import com.exchange.platform.research.api.response.AccountOrderView;
import com.exchange.platform.research.api.response.AccountPositionView;
import java.time.LocalDate;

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

    /** 日终恢复只推进到指定交易日。 */
    void synchronizeThrough(String accountId, LocalDate through);
    int processDueOrders();
    /** 受信历史报价预览，显式传入时钟及task/attempt。 */
    AccountOrderPreviewView historicalPreview(AccountService.HistoricalContext context, String accountId, AccountOrderRequest request);
    /** 受信历史委托复用原核算和幂等事务。 */
    AccountOrderView historicalSubmit(AccountService.HistoricalContext context, String accountId, AccountOrderRequest request);
    /** 已采用且本窗口到期的原H方案预览；不改变新委托的严格下一窗口。 */
    AccountOrderPreviewView historicalPlanPreview(AccountService.HistoricalContext context,
            String accountId, String executionId, AccountOrderRequest request);
    /** 复核原方案资格后在其生效窗口生成委托，沿原核算事务执行。 */
    AccountOrderView historicalPlanSubmit(AccountService.HistoricalContext context,
            String accountId, String executionId, AccountOrderRequest request);
    /** 受信历史权益/成交同步，不替换全局Clock。 */
    void historicalSynchronize(AccountService.HistoricalContext context, String accountId);

    /** Daily H-owned original plans share the existing order, reserve and fill transaction. */
    AccountOrderPreviewView dailyPlanPreview(String accountId, String executionId, AccountOrderRequest request);
    AccountOrderView dailyPlanSubmit(String accountId, String executionId, AccountOrderRequest request);
    /** Rebinding cancels pending originals and releases their original reserves. */
    void cancelStrategyOrders(String accountId);
    void cancelStrategyOrders(String accountId, String executionId);
}
