import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type { StrategyTemplateBuiltin, StrategyTemplateView } from '/@/types/strategyTemplate';

const root = '/api/v1/research/strategy-templates';
export function getStrategyTemplateBuiltins(): Promise<StrategyTemplateBuiltin[]> {
  return http.get(root + '/builtins');
}
export function queryStrategyTemplates(params: {
  keyword?: string;
  kind?: string;
  stage?: string;
  source?: string;
  capability?: string;
  pageNo: number;
  pageSize: number;
}): Promise<PageResult<StrategyTemplateView>> {
  return http.get(root, { params });
}
export function registerStrategyTemplate(
  identity: StrategyTemplateBuiltin,
): Promise<StrategyTemplateView> {
  return http.post(root, identity);
}
export function getStrategyTemplate(
  identity: StrategyTemplateBuiltin,
): Promise<StrategyTemplateView> {
  return http.get(
    root +
      '/' +
      encodeURIComponent(identity.templateCode) +
      '/versions/' +
      encodeURIComponent(identity.version),
  );
}
export function checkStrategyTemplate(
  identity: StrategyTemplateBuiltin,
  capability = '',
): Promise<StrategyTemplateView> {
  return http.post(
    root +
      '/' +
      encodeURIComponent(identity.templateCode) +
      '/versions/' +
      encodeURIComponent(identity.version) +
      '/checks',
    undefined,
    { headers: { 'X-Strategy-Check-Key': capability }, timeout: 30000 },
  );
}
