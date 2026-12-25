import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type {
  RuntimeDetail,
  RuntimeFeedback,
  RuntimeKind,
  RuntimeOverview,
  RuntimeQuery,
  RuntimeRow,
} from '/@/types/strategyRuntime';

const root = '/api/v1/research/strategy-runtime';
/** Bounded original facts, independent from executing code or fetching market data. */
export function listRuntime(
  kind: RuntimeKind,
  params: RuntimeQuery,
): Promise<PageResult<RuntimeRow>> {
  return http.get(`${root}/queries/${kind}`, { params });
}
/** The id names a saved fact, never a request to reconstruct the latest result. */
export function getRuntime(kind: RuntimeKind, id: string): Promise<RuntimeDetail> {
  return http.get(`${root}/queries/${kind}/${encodeURIComponent(id)}`);
}
/** Counts and recent rows use identity/time filters, without a cross-dimension status filter. */
export function getRuntimeOverview(
  params: Omit<RuntimeQuery, 'status' | 'eventId'>,
): Promise<RuntimeOverview> {
  return http.get(`${root}/queries/overview`, { params });
}
/** Environment failures are shown separately from the available S original. */
export function getRuntimeFeedback(id: string): Promise<RuntimeFeedback> {
  return http.get(`${root}/queries/decisions/${encodeURIComponent(id)}/feedback`);
}
/** G2 control endpoints retain their revision and historical-task guards. */
export function controlRuntime(
  id: string,
  expectedRevision: number,
  running: boolean,
): Promise<unknown> {
  return http.post(`${root}/instances/${encodeURIComponent(id)}/status`, {
    expectedRevision,
    running,
  });
}
/** A manual request cannot replace saved arrangement, parameters or logical time. */
export function triggerRuntime(id: string, eventType: string): Promise<unknown> {
  return http.post(`${root}/instances/${encodeURIComponent(id)}/events`, { eventType });
}
/** Cancellation and retry preserve original attempts. */
export function changeRuntimeEvent(id: string, action: 'cancel' | 'retry'): Promise<unknown> {
  return http.post(`${root}/events/${encodeURIComponent(id)}/${action}`);
}
