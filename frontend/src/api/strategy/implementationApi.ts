import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type { StrategyBuiltin, StrategyImplementationView } from '/@/types/strategyImplementation';

const root = '/api/v1/research/strategy-implementations';

/** 列出受信部署目录，不自动登记版本。 */
export function getStrategyBuiltins(): Promise<StrategyBuiltin[]> {
  return http.get(`${root}/builtins`);
}

/** 固定版本目录；分页与筛选均由服务端校验。 */
export function queryStrategyImplementations(params: {
  keyword?: string;
  kind?: string;
  stage?: string;
  source?: string;
  pageNo: number;
  pageSize: number;
}): Promise<PageResult<StrategyImplementationView>> {
  return http.get(root, { params });
}

/** 从受信目录登记具体版本，服务端保存原字节及声明。 */
export function registerStrategyImplementation(
  request: StrategyBuiltin,
): Promise<StrategyImplementationView> {
  return http.post(root, request);
}

/** 原版本路径包含完整逻辑身份，不使用浮动最新版。 */
function versionPath(identity: StrategyBuiltin): string {
  return `${root}/${encodeURIComponent(identity.implementationCode)}/versions/${encodeURIComponent(
    identity.version,
  )}`;
}

/** 读取原元数据不触发检查或运行。 */
export function getStrategyImplementation(
  identity: StrategyBuiltin,
): Promise<StrategyImplementationView> {
  return http.get(versionPath(identity));
}

/** 显式重新检查SQL原字节及依赖，保留登记原检查。 */
export function checkStrategyImplementation(
  identity: StrategyBuiltin,
): Promise<StrategyImplementationView> {
  return http.post(`${versionPath(identity)}/checks`);
}
