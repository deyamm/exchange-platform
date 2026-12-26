import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type {
  BacktestTaskRequest,
  BacktestTaskSummaryView,
  BacktestTaskView,
  BacktestValidation,
  BacktestObservation,
} from '/@/types/backtest';

const root = '/api/v1/research/backtest-tasks';
/** Saves one immutable plan; the request key survives uncertain responses. */
export function createBacktestTask(request: BacktestTaskRequest): Promise<BacktestTaskView> {
  return http.post(root, request, { timeout: 120000 });
}
/** Static checks read no investment state and never execute a strategy. */
export function validateBacktestTask(request: BacktestTaskRequest): Promise<BacktestValidation> {
  return http.post(`${root}/validate`, request, { timeout: 120000 });
}
/** Original B facts remain readable when calculation services are unavailable. */
export function getBacktestTask(id: string): Promise<BacktestTaskView> {
  return http.get(`${root}/${encodeURIComponent(id)}`);
}
/** Stable server order and bounded paging. */
export function listBacktestTasks(pageNo: number): Promise<PageResult<BacktestTaskSummaryView>> {
  return http.get(root, { params: { pageNo, pageSize: 20 } });
}
/** Explicit current observations never overwrite the fixed creation basis. */
export function checkBacktestTask(id: string): Promise<BacktestObservation> {
  return http.post(`${root}/${encodeURIComponent(id)}/check`, undefined, { timeout: 120000 });
}
