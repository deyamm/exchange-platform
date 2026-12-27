import http from '/@/utils/http';
import type { RuntimeInstance } from '/@/types/strategyRuntime';

/** Fixed H identity and original instance; a reservation may await retryable admission. */
export interface DailyBinding {
  id: string;
  accountId: string;
  previousBindingId: string | null;
  strategyId: string;
  versionId: string;
  version: string;
  confirmationMode: 'MANUAL' | 'AUTO';
  arrangement: Record<string, string>;
  instanceId: string | null;
  instance: RuntimeInstance | null;
  endedAt: string | null;
}

/** H original adoption/plan/result; amounts remain decimal strings in the retained JSON. */
export interface DailyExecution {
  id: string;
  decisionId: string;
  instanceId: string;
  adoptionStatus: string;
  executionStatus: string;
  effectiveDate: string | null;
  revision: number;
  reason: string;
  configuration: unknown;
  plan: unknown;
  result: unknown;
}

export interface DailyHistory {
  total: number;
  records: DailyExecution[];
  bindings: DailyBinding[];
}

function root(id: string): string {
  return `/api/v1/research/accounts/${encodeURIComponent(id)}/strategy-runtime`;
}

/** GET only reads originals; it cannot synchronize accounts or execute a strategy. */
export function getDailyBinding(id: string): Promise<DailyBinding | null> {
  return http.get(root(id));
}

export function getDailyHistory(id: string, pageNo = 1): Promise<DailyHistory> {
  return http.get(`${root(id)}/history`, { params: { pageNo, pageSize: 20 } });
}

/** New fixed version is checked before replacing the previous binding. */
export function bindDailyStrategy(
  id: string,
  input: {
    expectedVersion: number;
    strategyId: string;
    version: string;
    arrangement: Record<string, string>;
    confirmationMode: 'MANUAL' | 'AUTO';
  },
): Promise<DailyBinding> {
  return http.post(`${root(id)}/binding`, input);
}

export function admitDailyStrategy(id: string): Promise<RuntimeInstance> {
  return http.post(`${root(id)}/admit`, {});
}

export function controlDailyStrategy(
  id: string,
  expectedRevision: number,
  running: boolean,
): Promise<RuntimeInstance> {
  return http.post(`${root(id)}/status`, { expectedRevision, running });
}

export function useCustomManagement(id: string, expectedVersion: number): Promise<void> {
  return http.post(`${root(id)}/custom`, { expectedVersion });
}

/** Preview and confirmation are explicit writes, never implicit effects of reading details. */
export function changeDailyExecution(
  id: string,
  execution: DailyExecution,
  action: 'preview' | 'confirm' | 'cancel',
): Promise<DailyExecution> {
  return http.post(
    `${root(id)}/executions/${encodeURIComponent(execution.id)}/${action}`,
    action === 'preview' ? {} : { expectedRevision: execution.revision },
  );
}

export function getDailyExecution(id: string, executionId: string): Promise<DailyExecution> {
  return http.get(`${root(id)}/executions/${encodeURIComponent(executionId)}`);
}
