package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.*;
import com.exchange.platform.research.api.response.*;
import java.time.OffsetDateTime;

/** H账户及资金事务边界；内部预留没有用户HTTP入口。 */
public interface AccountService {
    /** 查询本部署个人日常账户。 */
    PageResult<AccountView> page(int pageNo, int pageSize);
    /** 日常查询拒绝历史身份。 */
    AccountView get(String id);
    /** 主档、初始流水和份额同事务创建。 */
    AccountView create(AccountCreateRequest request);
    /** 版本保护基础编辑，可清除基准。 */
    AccountView update(String id, AccountUpdateRequest request);
    /** 停用前拒绝尚未处理的资金预留。 */
    AccountView status(String id, AccountStatusRequest request);
    /** 日常外部资金流，重试返回原结果。 */
    AccountView cashFlow(String id, AccountCashFlowRequest request);
    /** 原流水分页，不触发重算。 */
    PageResult<AccountLedgerView> ledger(String id, int pageNo, int pageSize);
    /** 同一状态下核对流水及ACTIVE预留。 */
    AccountReconciliationView reconcile(String id);
    /** 内部消费方按真实身份预留资金。 */
    AccountView reserve(String id, String eventId, String reservationId, String amount);
    /** 拒绝/取消后的安全释放，只允许一次终态。 */
    AccountView release(String id, String eventId, String reservationId);
    /** 实际成交扣款；不赎份额，并阻止继续沿用纯现金估值。 */
    AccountView settle(String id, String eventId, String reservationId, String amount);
    /** 卖出回款/公司行为现金增加；只由H内部交易事务调用。 */
    AccountView creditSecurityCash(String id, String eventId, String relatedId, String amount, String eventType);
    /** 仅进程内可信任务调用，普通Controller不暴露此能力。 */
    AccountView initializeHistorical(HistoricalContext context, AccountCreateRequest request);
    /** 继承B原计划已固定的基准身份，不用机器当前主数据替换历史身份。 */
    AccountView initializeHistorical(HistoricalContext context, AccountCreateRequest request, AccountView.Benchmark benchmark);
    /** 按任务/尝试读取唯一账户关系；不存在返回null，不触发写入。 */
    AccountView historicalAttempt(HistoricalContext context);
    /** 历史资产核对仍使用H原流水及预留。 */
    AccountReconciliationView reconcileHistorical(HistoricalContext context, String id);
    /** 所属任务及尝试严格匹配才能查询历史状态。 */
    AccountView historical(HistoricalContext context, String id);

    /** Trusted history only; shares the existing funds transaction, never exposed by Controller. */
    AccountView historicalFunds(HistoricalContext context, String id, String operation, String eventId,
        String relatedId, String amount, String eventType);

    /** 可信任务/尝试和显式历史业务时点，不从普通HTTP绑定。 */
    record HistoricalContext(String taskId, String attemptId, OffsetDateTime businessTime) {
    }
}
