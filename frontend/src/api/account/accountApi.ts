import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type {
  AccountLedgerView,
  AccountReconciliationView,
  AccountView,
  AccountCorporateActionView,
  AccountOrderPreviewView,
  AccountOrderView,
  AccountPositionView,
  AccountReturnView,
} from '/@/types/account';

/** 显式计算日终区间；客户端不能提交估值或基准物理绑定。 */
export function calculateAccountReturns(
  id: string,
  request: {
    eventId: string;
    startDate: string;
    endDate: string;
    expectedResult?: unknown;
  },
): Promise<AccountReturnView> {
  return http.post(`/api/v1/research/accounts/${encodeURIComponent(id)}/returns`, request);
}

/** 查询收益摘要，不触发行情读取或计算。 */
export function getAccountReturns(id: string, pageNo = 1): Promise<PageResult<AccountReturnView>> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}/returns`, {
    params: { pageNo, pageSize: 20 },
  });
}

/** 读取已保存结果和源修订提示。 */
export function getAccountReturn(id: string, returnId: string): Promise<AccountReturnView> {
  return http.get(
    `/api/v1/research/accounts/${encodeURIComponent(id)}/returns/${encodeURIComponent(returnId)}`,
  );
}

/** 读取有界日常自定义账户列表。 */
export function queryAccounts(pageNo = 1): Promise<PageResult<AccountView>> {
  return http.get('/api/v1/research/accounts', { params: { pageNo, pageSize: 20 } });
}
/** 账户详情沿稳定H身份读取。 */
export function getAccount(id: string): Promise<AccountView> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}`);
}
/** 创建账户与初始资金在服务端单一事务提交。 */
export function createAccount(request: {
  eventId: string;
  code: string;
  name: string;
  description?: string;
  initialCash: string;
  benchmarkCode?: string;
}): Promise<AccountView> {
  return http.post('/api/v1/research/accounts', request);
}
/** 以账户修订保护基础字段编辑。 */
export function updateAccount(
  id: string,
  request: { version: number; name: string; description?: string; benchmarkCode?: string },
): Promise<AccountView> {
  return http.put(`/api/v1/research/accounts/${encodeURIComponent(id)}`, request);
}
/** 启停仅改变管理状态，不删除账务。 */
export function setAccountStatus(
  id: string,
  version: number,
  enabled: boolean,
): Promise<AccountView> {
  return http.post(`/api/v1/research/accounts/${encodeURIComponent(id)}/status`, {
    version,
    enabled,
  });
}
/** 虚拟入出金使用持久业务事件身份重试。 */
export function postAccountCashFlow(
  id: string,
  request: { eventId: string; direction: 'DEPOSIT' | 'WITHDRAW'; amount: string; reason: string },
): Promise<AccountView> {
  return http.post(`/api/v1/research/accounts/${encodeURIComponent(id)}/cash-flows`, request);
}
/** 查询原流水，不在读取时重新计算份额。 */
export function getAccountLedger(id: string, pageNo = 1): Promise<PageResult<AccountLedgerView>> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}/ledger`, {
    params: { pageNo, pageSize: 20 },
  });
}
/** 对账使用服务端同一事务快照。 */
export function reconcileAccount(id: string): Promise<AccountReconciliationView> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}/reconciliation`);
}
/** 依据服务端股票身份和已发布日历预览日级参考价。 */
export function previewAccountOrder(
  id: string,
  request: {
    eventId: string;
    assetCode: string;
    side: 'BUY' | 'SELL';
    quantity: string;
    version: number;
  },
): Promise<AccountOrderPreviewView> {
  return http.post(`/api/v1/research/accounts/${encodeURIComponent(id)}/orders/preview`, request);
}
/** 提交持久待处理全量委托并由服务端预留现金或股份。 */
export function submitAccountOrder(
  id: string,
  request: {
    eventId: string;
    assetCode: string;
    side: 'BUY' | 'SELL';
    quantity: string;
    version: number;
    previewFingerprint: string;
  },
): Promise<AccountOrderView> {
  return http.post(`/api/v1/research/accounts/${encodeURIComponent(id)}/orders`, request);
}
/** 取消待处理委托并释放原有预留。 */
export function cancelAccountOrder(id: string, eventId: string): Promise<AccountOrderView> {
  return http.post(
    `/api/v1/research/accounts/${encodeURIComponent(id)}/orders/${encodeURIComponent(
      eventId,
    )}/cancel`,
  );
}
/** 查询原委托/成交事实。 */
export function getAccountOrders(id: string, pageNo = 1): Promise<PageResult<AccountOrderView>> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}/orders`, {
    params: { pageNo, pageSize: 20 },
  });
}
/** 查询持仓数量、移动成本、盈亏及估值日期。 */
export function getAccountPositions(
  id: string,
  pageNo = 1,
): Promise<PageResult<AccountPositionView>> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}/positions`, {
    params: { pageNo, pageSize: 20 },
  });
}
/** 查询持久化公司行为及计算依据。 */
export function getAccountCorporateActions(
  id: string,
  pageNo = 1,
): Promise<PageResult<AccountCorporateActionView>> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}/corporate-actions`, {
    params: { pageNo, pageSize: 20 },
  });
}

/** 快照分页只读取保存事实，日期空白时列出全部交易日。 */
export function getAccountSnapshots(
  id: string,
  tradeDate = '',
  pageNo = 1,
): Promise<PageResult<import('/@/types/account').AccountSnapshotView>> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}/snapshots`, {
    params: { tradeDate: tradeDate || undefined, pageNo, pageSize: 20 },
  });
}
/** 指定原版及逐证券依据，不请求即时估值。 */
export function getAccountSnapshot(
  id: string,
  snapshotId: string,
): Promise<import('/@/types/account').AccountSnapshotView> {
  return http.get(
    `/api/v1/research/accounts/${encodeURIComponent(id)}/snapshots/${encodeURIComponent(
      snapshotId,
    )}`,
  );
}
/** 形成已闭市交易日快照，服务端统一锁定及核对账务。 */
export function correctAccountSnapshot(
  id: string,
  snapshotId: string,
  request: { eventId: string; reason: string },
): Promise<import('/@/types/account').AccountSnapshotView> {
  return http.post(
    `/api/v1/research/accounts/${encodeURIComponent(id)}/snapshots/${encodeURIComponent(
      snapshotId,
    )}/corrections`,
    request,
  );
}

/** 查询日终收益；省略日期时读取最近一年区间，不新增报告。 */
export function queryAccountReturns(
  id: string,
  startDate?: string,
  endDate?: string,
): Promise<AccountReturnView | null> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}/returns/series`, {
    params: { startDate, endDate },
  });
}

/** 查询和重试日终维护，正常查询没有写入副作用。 */
export function getAccountDailyValuation(
  id: string,
): Promise<import('/@/types/account').AccountDailyValuationView | null> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}/daily-valuations`);
}

export function retryAccountDailyValuation(id: string): Promise<void> {
  return http.post(`/api/v1/research/accounts/${encodeURIComponent(id)}/daily-valuations/retry`);
}
