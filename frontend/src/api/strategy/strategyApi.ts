import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type { StrategySaveRequest, StrategyView } from '/@/types/strategy';

const root = '/api/v1/research/strategies';
export function listStrategies(params: {
  keyword?: string;
  status?: string;
  mode?: string;
  styleTag?: string;
  methodTag?: string;
  templateCode?: string;
  pageNo: number;
  pageSize: number;
}): Promise<PageResult<StrategyView>> {
  return http.get(root, { params });
}
export function getStrategy(id: string): Promise<StrategyView> {
  return http.get(root + '/' + encodeURIComponent(id));
}
export function createStrategy(value: StrategySaveRequest, capability = ''): Promise<StrategyView> {
  return http.post(root, value, {
    headers: { 'X-Strategy-Check-Key': capability },
    timeout: 120000,
  });
}
export function updateStrategy(
  id: string,
  value: StrategySaveRequest,
  capability = '',
): Promise<StrategyView> {
  return http.put(root + '/' + encodeURIComponent(id), value, {
    headers: { 'X-Strategy-Check-Key': capability },
    timeout: 120000,
  });
}
export function copyStrategy(
  id: string,
  value: { code: string; name: string },
  capability = '',
): Promise<StrategyView> {
  return http.post(root + '/' + encodeURIComponent(id) + '/copies', value, {
    headers: { 'X-Strategy-Check-Key': capability },
    timeout: 120000,
  });
}
export function setStrategyActive(id: string, active: boolean): Promise<StrategyView> {
  return http.post(root + '/' + encodeURIComponent(id) + '/status', { active });
}
