import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type { AccountLedgerView, AccountReconciliationView, AccountView, AccountCorporateActionView,
  AccountOrderPreviewView, AccountOrderView, AccountPositionView } from '/@/types/account';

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
export function previewAccountOrder(id: string, request: { eventId: string; assetCode: string; side: 'BUY' | 'SELL'; quantity: string; version: number }): Promise<AccountOrderPreviewView> {
  return http.post(`/api/v1/research/accounts/${encodeURIComponent(id)}/orders/preview`, request);
}
/** 提交持久待处理全量委托并由服务端预留现金或股份。 */
export function submitAccountOrder(id: string, request: { eventId: string; assetCode: string; side: 'BUY' | 'SELL'; quantity: string; version: number; previewFingerprint: string }): Promise<AccountOrderView> {
  return http.post(`/api/v1/research/accounts/${encodeURIComponent(id)}/orders`, request);
}
/** 取消待处理委托并释放原有预留。 */
export function cancelAccountOrder(id: string, eventId: string): Promise<AccountOrderView> {
  return http.post(`/api/v1/research/accounts/${encodeURIComponent(id)}/orders/${encodeURIComponent(eventId)}/cancel`);
}
/** 查询原委托/成交事实。 */
export function getAccountOrders(id: string, pageNo = 1): Promise<PageResult<AccountOrderView>> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}/orders`, { params: { pageNo, pageSize: 20 } });
}
/** 查询持仓数量、移动成本、盈亏及估值日期。 */
export function getAccountPositions(id: string, pageNo = 1): Promise<PageResult<AccountPositionView>> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}/positions`, { params: { pageNo, pageSize: 20 } });
}
/** 查询持久化公司行为及计算依据。 */
export function getAccountCorporateActions(id: string, pageNo = 1): Promise<PageResult<AccountCorporateActionView>> {
  return http.get(`/api/v1/research/accounts/${encodeURIComponent(id)}/corporate-actions`, { params: { pageNo, pageSize: 20 } });
}
