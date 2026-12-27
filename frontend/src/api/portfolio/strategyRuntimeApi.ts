import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type { RuntimeInstance } from '/@/types/strategyRuntime';
import type { PortfolioAdoption } from '/@/types/portfolio';

/** P owns the object, attempt and fixed version; clients supply schedule or revision only. */
function root(id: string): string {
  return `/api/v1/research/portfolios/${encodeURIComponent(id)}/strategy-runtime`;
}

/** Read an original binding without preparing current investment state. */
export function getPortfolioRuntime(id: string): Promise<RuntimeInstance | null> {
  return http.get(root(id));
}

/** The unique lifetime instance is created stopped, then explicitly started. */
export function createPortfolioRuntime(
  id: string,
  arrangement: Record<string, string>,
): Promise<RuntimeInstance> {
  return http.post(root(id), { arrangement });
}

/** Pause atomically cancels pending P targets; resume keeps the same instance. */
export function controlPortfolioRuntime(
  id: string,
  expectedRevision: number,
  running: boolean,
): Promise<RuntimeInstance> {
  return http.post(`${root(id)}/status`, { expectedRevision, running });
}

/** Bounded original adoption history; a GET never adopts or calculates. */
export function getPortfolioAdoptions(
  id: string,
  pageNo = 1,
): Promise<PageResult<PortfolioAdoption>> {
  return http.get(`${root(id)}/adoptions`, { params: { pageNo, pageSize: 20 } });
}

/** Original reference state/evidence remains available with sources offline. */
export function getPortfolioStrategyState(
  id: string,
  stateId: string,
): Promise<Record<string, unknown>> {
  return http.get(`${root(id)}/states/${encodeURIComponent(stateId)}`);
}
