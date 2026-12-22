import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type { AccountLedgerView, AccountReconciliationView, AccountView } from '/@/types/account';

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
