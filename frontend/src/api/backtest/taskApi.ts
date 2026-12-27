import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type {
  BacktestTaskRequest,
  BacktestTaskSummaryView,
  BacktestTaskView,
  BacktestValidation,
  BacktestObservation,
  BacktestAttempt,
  BacktestEvent,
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

/** Accept a first run or an explicit new attempt from the last failed/cancelled attempt. */
export function startBacktestAttempt(
  task: string,
  request: { requestKey: string; previousAttemptId?: string },
): Promise<BacktestAttempt> {
  return http.post(`${root}/${encodeURIComponent(task)}/attempts`, request);
}
/** Cancellation is durable; leaving the page does not cancel an attempt. */
export function cancelBacktestAttempt(task: string, attempt: string): Promise<BacktestAttempt> {
  return http.post(
    `${root}/${encodeURIComponent(task)}/attempts/${encodeURIComponent(attempt)}/cancel`,
  );
}
/** Saved control facts never trigger calculation. */
export function listBacktestAttempts(
  task: string,
  pageNo: number,
): Promise<PageResult<BacktestAttempt>> {
  return http.get(`${root}/${encodeURIComponent(task)}/attempts`, {
    params: { pageNo, pageSize: 20 },
  });
}
export function getBacktestAttempt(task: string, attempt: string): Promise<BacktestAttempt> {
  return http.get(`${root}/${encodeURIComponent(task)}/attempts/${encodeURIComponent(attempt)}`);
}
/** Original boundary receipts, with bounded pagination. */
export function listBacktestEvents(
  task: string,
  attempt: string,
  pageNo: number,
): Promise<PageResult<BacktestEvent>> {
  return http.get(
    `${root}/${encodeURIComponent(task)}/attempts/${encodeURIComponent(attempt)}/events`,
    { params: { pageNo, pageSize: 20 } },
  );
}

/** Explicit computation freezes one immutable success; GET never computes. */
export function formBacktestAnalysis(
  task: string,
  attempt: string,
): Promise<import('/@/types/backtest').BacktestAnalysis> {
  return http.post(
    `${root}/${encodeURIComponent(task)}/attempts/${encodeURIComponent(attempt)}/analysis`,
    {},
    { timeout: 120000 },
  );
}
export function getBacktestAnalysis(
  task: string,
  attempt: string,
  id?: string,
): Promise<import('/@/types/backtest').BacktestAnalysis> {
  return http.get(
    `${root}/${encodeURIComponent(task)}/attempts/${encodeURIComponent(attempt)}/analysis${
      id ? `/${encodeURIComponent(id)}` : ''
    }`,
  );
}
/** Queries page original saved facts and never reread current holdings or prices. */
export function listBacktestAnalysisFacts(
  task: string,
  attempt: string,
  id: string,
  filter: import('/@/types/backtest').BacktestFactFilter,
): Promise<PageResult<Record<string, unknown>>> {
  return http.get(
    `${root}/${encodeURIComponent(task)}/attempts/${encodeURIComponent(
      attempt,
    )}/analysis/${encodeURIComponent(id)}/facts`,
    { params: filter },
  );
}

/** B-06 reads retained originals without invoking execution or analysis formation. */
export function listBacktestResults(
  filter: import('/@/types/backtest').BacktestResultFilter,
): Promise<PageResult<import('/@/types/backtest').BacktestResultSummary>> {
  return http.get('/api/v1/research/backtest-results', { params: filter });
}
export function getBacktestResult(
  task: string,
  attempt: string,
): Promise<import('/@/types/backtest').BacktestResultDetail> {
  return http.get(
    `/api/v1/research/backtest-results/${encodeURIComponent(task)}/${encodeURIComponent(attempt)}`,
  );
}
export function saveBacktestResultLabels(
  task: string,
  attempt: string,
  request: { revision: number; labels: string[] },
): Promise<import('/@/types/backtest').BacktestResultDetail['annotation']> {
  return http.put(
    `/api/v1/research/backtest-results/${encodeURIComponent(task)}/${encodeURIComponent(
      attempt,
    )}/labels`,
    request,
  );
}
export function compareBacktestResults(
  results: import('/@/types/backtest').BacktestResultIdentity[],
): Promise<import('/@/types/backtest').BacktestComparison> {
  return http.post('/api/v1/research/backtest-results/compare', { results });
}
