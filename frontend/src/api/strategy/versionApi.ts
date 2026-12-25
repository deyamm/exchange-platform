import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type { StrategyView } from '/@/types/strategy';

/** Immutable history is separate from editable draft state. */
export interface StrategyVersionView {
  id: string;
  strategyId: string;
  version: string;
  draftRevision: number;
  snapshot: Record<string, unknown>;
  createdAt: string;
}
const root = (id: string) => `/api/v1/research/strategies/${encodeURIComponent(id)}/versions`;
const fixed = (id: string, version: string) => `${root(id)}/${encodeURIComponent(version)}`;
/** Publish only the persisted draft revision. */
export function publishStrategy(
  id: string,
  version: string,
  expectedRevision: number,
  capability = '',
): Promise<StrategyVersionView> {
  return http.post(
    root(id),
    { version, expectedRevision },
    { headers: { 'X-Strategy-Check-Key': capability }, timeout: 120000 },
  );
}
/** A bounded history list never refreshes dependencies. */
export function listStrategyVersions(
  id: string,
  pageNo: number,
): Promise<PageResult<StrategyVersionView>> {
  return http.get(root(id), { params: { pageNo, pageSize: 20 } });
}
/** Explicit read by fixed version. */
export function getStrategyVersion(id: string, version: string): Promise<StrategyVersionView> {
  return http.get(fixed(id, version));
}
/** Compare stored values and dependency definitions. */
export function compareStrategyVersions(
  id: string,
  left: string,
  right: string,
): Promise<unknown[]> {
  return http.get(`${root(id)}/compare`, { params: { left, right } });
}
/** Fresh observation is displayed separately from the original. */
export function checkStrategyVersion(
  id: string,
  version: string,
  capability = '',
): Promise<Record<string, unknown>> {
  return http.post(`${fixed(id, version)}/check`, undefined, {
    headers: { 'X-Strategy-Check-Key': capability },
    timeout: 120000,
  });
}
/** Replace a draft under its revision guard. */
export function restoreStrategyVersion(
  id: string,
  version: string,
  expectedRevision: number,
  capability = '',
): Promise<StrategyView> {
  return http.post(
    `${fixed(id, version)}/draft`,
    { expectedRevision },
    { headers: { 'X-Strategy-Check-Key': capability }, timeout: 120000 },
  );
}
/** Only historical metadata/raw values are copied to the new identity. */
export function copyStrategyVersion(
  id: string,
  version: string,
  code: string,
  name: string,
  capability = '',
): Promise<StrategyView> {
  return http.post(
    `${fixed(id, version)}/copies`,
    { code, name },
    { headers: { 'X-Strategy-Check-Key': capability }, timeout: 120000 },
  );
}
