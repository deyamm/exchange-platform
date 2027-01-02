import http from '/@/utils/http';
import type { AccountAnalysisReport } from '/@/types/portfolio/accountAnalysis';

/** 保存所选日期分析，页面结果只用于核对。 */
export function createAccountAnalysis(
  id: string,
  fromDate: string,
  toDate: string,
  eventId: string,
  expectedResult?: AccountAnalysisReport['result'],
): Promise<AccountAnalysisReport> {
  return http.post(`/api/v1/research/portfolios/${encodeURIComponent(id)}/account-analysis`, {
    fromDate,
    toDate,
    eventId,
    expectedResult,
  });
}
export function getAccountAnalysis(id: string, reportId: string): Promise<AccountAnalysisReport> {
  return http.get(
    `/api/v1/research/portfolios/${encodeURIComponent(
      id,
    )}/account-analysis/results/${encodeURIComponent(reportId)}`,
  );
}
export function pageAccountAnalyses(
  id: string,
  pageNo = 1,
): Promise<import('/@/types/common').PageResult<AccountAnalysisReport>> {
  return http.get(
    `/api/v1/research/portfolios/${encodeURIComponent(id)}/account-analysis/results`,
    { params: { pageNo, pageSize: 20 } },
  );
}
import type {
  PortfolioStructureRequest,
  PortfolioStructureResult,
} from '/@/types/portfolio/structure';

import type { PageResult } from '/@/types/common';
import type {
  PortfolioConfigurationStateView,
  PortfolioAssetCapability,
  PortfolioDraftMember,
  PortfolioDraftView,
  PortfolioPage,
  PortfolioSaveRequest,
  PortfolioView,
  PortfolioValuationState,
} from '/@/types/portfolio';

/** P-05只读查询原P事实，日期/分母来自本次提交的条件。 */
export function getPortfolioStructure(
  id: string,
  params: PortfolioStructureRequest,
): Promise<PortfolioStructureResult> {
  return http.get(`/api/v1/research/portfolios/${encodeURIComponent(id)}/structure`, { params });
}

/** 读取P保存的已保存结果，查询不会触发市场取数或重算。 */
export function getPortfolioValuations(id: string, pageNo = 1): Promise<PortfolioValuationState> {
  return http.get(`/api/v1/research/portfolios/${encodeURIComponent(id)}/valuations`, {
    params: { pageNo, pageSize: 20 },
  });
}

/** 顺序补算或显式修订；失败不自动重放，按结果刷新有效链。 */
export function calculatePortfolioValuations(
  id: string,
  request: { throughDate: string; revisesSnapshotId?: string; reason?: string },
): Promise<{
  calculatedDays: number;
  latestDate: string | null;
  complete: boolean;
  diagnostic: string | null;
}> {
  return http.post(`/api/v1/research/portfolios/${encodeURIComponent(id)}/valuations`, request);
}

/** 拉取服务端决定的组合资产能力。 */
export function queryPortfolioCapabilities(): Promise<PortfolioAssetCapability[]> {
  return http.get('/api/v1/research/portfolios/capabilities');
}

/** 查询有界主档分页。 */
export function queryPortfolioPage(
  params: Record<string, string | number | undefined>,
): Promise<PortfolioPage> {
  return http.get('/api/v1/research/portfolios', { params });
}

/** 读取稳定身份对应的主档。 */
export function getPortfolio(id: string): Promise<PortfolioView> {
  return http.get(`/api/v1/research/portfolios/${encodeURIComponent(id)}`);
}

/** 创建独立自定义草稿。 */
export function createPortfolio(request: PortfolioSaveRequest): Promise<PortfolioView> {
  return http.post('/api/v1/research/portfolios', request);
}

/** 按版本全量替换可编辑基础字段。 */
export function updatePortfolio(
  id: string,
  request: PortfolioSaveRequest & { version: number },
): Promise<PortfolioView> {
  return http.put(`/api/v1/research/portfolios/${encodeURIComponent(id)}`, request);
}

/** 复制主档产生新身份。 */
export function copyPortfolio(
  id: string,
  request: { code: string; name: string; version: number },
): Promise<PortfolioView> {
  return http.post(`/api/v1/research/portfolios/${encodeURIComponent(id)}/copy`, request);
}

/** 归档未发布主档。 */
export function archivePortfolio(id: string, version: number): Promise<PortfolioView> {
  return http.post(`/api/v1/research/portfolios/${encodeURIComponent(id)}/archive`, { version });
}

/** 删除未发布主档。 */
export function deletePortfolio(id: string, version: number): Promise<void> {
  return http.delete(`/api/v1/research/portfolios/${encodeURIComponent(id)}`, {
    params: { version },
  });
}

/** 读取当前独立组合草稿，现金由服务端依剩余比例派生。 */
export function getPortfolioDraft(id: string): Promise<PortfolioDraftView> {
  return http.get(`/api/v1/research/portfolios/${encodeURIComponent(id)}/draft`);
}

/** 整组替换成员/顺序/权重；比例以字符串保持精度。 */
export function savePortfolioDraft(
  id: string,
  version: number,
  members: PortfolioDraftMember[],
): Promise<PortfolioDraftView> {
  return http.put(`/api/v1/research/portfolios/${encodeURIComponent(id)}/draft`, {
    version,
    members: members.map(({ assetType, assetCode, weightPercent }) => ({
      assetType,
      assetCode,
      weightPercent,
    })),
  });
}

/** 由服务端按成员顺序等权分配并固定尾差。 */
export function equalWeightPortfolioDraft(
  id: string,
  version: number,
  memberCount: number,
): Promise<string[]> {
  return http.post(`/api/v1/research/portfolios/${encodeURIComponent(id)}/draft/equal-weight`, {
    version,
    memberCount,
  });
}

/** 执行提交前规则校验，不创建发布或生效事实。 */
export function validatePortfolioDraft(id: string, version: number): Promise<PortfolioDraftView> {
  return http.post(`/api/v1/research/portfolios/${encodeURIComponent(id)}/draft/validate`, {
    version,
  });
}

/** 指数候选仅来自A已发布市场主数据。 */
export function searchPortfolioBenchmarks(
  keyword: string,
): Promise<Array<{ targetCode: string; targetName: string }>> {
  return http
    .post('/api/v1/analytics/master-data/search', {
      typeCode: 'MARKET_ASSET_INDEX',
      keywords: keyword,
      keywordFields: ['assetCode', 'assetName'],
      orderBy: 'assetCode',
      ascending: true,
      pageNo: 1,
      pageSize: 20,
    })
    .then((page: PageResult<Record<string, unknown>>) =>
      page.records.map((row) => ({
        targetCode: String(row.assetCode),
        targetName: String(row.assetName || row.assetCode),
      })),
    );
}

/** 从原记录读取生效、待生效及有界历史页。 */
export function getPortfolioConfigurations(
  id: string,
  pageNo = 1,
): Promise<PortfolioConfigurationStateView> {
  return http.get(`/api/v1/research/portfolios/${encodeURIComponent(id)}/configurations`, {
    params: { pageNo, pageSize: 20 },
  });
}

/** 已保存完整草稿的发布/调仓，版本过期时拒绝，失败不自动重试。 */
export function submitPortfolioConfiguration(
  id: string,
  version: number,
): Promise<PortfolioConfigurationStateView> {
  return http.post(`/api/v1/research/portfolios/${encodeURIComponent(id)}/configurations`, {
    version,
  });
}

/** 仅撤销指定未生效项，原已替换项不复活。 */
export function cancelPortfolioConfiguration(
  id: string,
  configurationId: string,
  version: number,
): Promise<PortfolioConfigurationStateView> {
  return http.post(
    `/api/v1/research/portfolios/${encodeURIComponent(id)}/configurations/${encodeURIComponent(
      configurationId,
    )}/cancel`,
    { version },
  );
}

/** Reads local fixed metadata only; no admission/evaluation is triggered. */
export function getPortfolioStrategy(
  id: string,
): Promise<import('/@/types/portfolio').PortfolioStrategyView> {
  return http.get(`/api/v1/research/portfolios/${encodeURIComponent(id)}/strategy`);
}

/** H-owned read projection; never invokes independent portfolio valuation/configuration. */
export function getAccountPortfolio(
  id: string,
  pageNo = 1,
): Promise<import('/@/types/portfolio').AccountPortfolioDetail> {
  return http.get(`/api/v1/research/portfolios/${encodeURIComponent(id)}/account`, {
    params: { pageNo, pageSize: 20 },
  });
}

/** 汇总选中DAILY账户的H日终；差异账户由服务端诊断并排除出完整总额。 */
export function summarizeDailyAccounts(
  accountIds: string[],
  tradeDate: string,
): Promise<{
  tradeDate: string;
  currency: string;
  totalAssets: string | null;
  cash: string | null;
  securitiesValue: string | null;
  complete: boolean;
  selectedCount: number;
  accounts: Array<{
    accountId: string;
    accountCode: string;
    accountName: string;
    status: string;
    snapshotId: string | null;
    revision: number | null;
    accountVersion: string | null;
    totalAssets: string | null;
    cash: string | null;
    marketValue: string | null;
    diagnostic: string | null;
    currency: string;
    valuationDate: string | null;
    currentVersion: string;
    weight: string | null;
    returnId: string | null;
    returnStartDate: string | null;
    returnEndDate: string | null;
    netValue: string | null;
    intervalReturn: string | null;
    returnDiagnostic: string | null;
  }>;
  positions: Array<{
    assetCode: string;
    assetName: string;
    accountCount: number;
    marketValue: string;
  }>;
  diagnostics: string[];
}> {
  return http.get('/api/v1/research/portfolios/accounts/summary', {
    params: { accountIds: accountIds.join(','), tradeDate },
  });
}

/** 分析并保存记录；相同eventId重试返回记录，不重取市场数据。 */
export function createPortfolioPerformance(
  id: string,
  request: import('/@/types/portfolio/performance').PerformanceRequest & {
    eventId: string;
    expectedResult?: unknown;
  },
): Promise<import('/@/types/portfolio/performance').PortfolioPerformanceReport> {
  return http.post(`/api/v1/research/portfolios/${encodeURIComponent(id)}/performance`, request);
}

/** 已保存结果重载无计算/行情副作用。 */
export function getPortfolioPerformanceReport(
  id: string,
  reportId: string,
): Promise<import('/@/types/portfolio/performance').PortfolioPerformanceReport> {
  return http.get(
    `/api/v1/research/portfolios/${encodeURIComponent(id)}/performance/results/${encodeURIComponent(
      reportId,
    )}`,
  );
}

/** 记录历史按日期/ID倒序，每页20条。 */
export function getPortfolioPerformanceHistory(
  id: string,
  pageNo = 1,
): Promise<PageResult<import('/@/types/portfolio/performance').PortfolioPerformanceReport>> {
  return http.get(`/api/v1/research/portfolios/${encodeURIComponent(id)}/performance/results`, {
    params: { pageNo, pageSize: 20 },
  });
}

/** 查询组合表现，不保存报告。 */
export function queryPortfolioPerformance(
  id: string,
  params: import('/@/types/portfolio/performance').PerformanceRequest,
): Promise<import('/@/types/portfolio/performance').PortfolioPerformanceResult> {
  return http.get(`/api/v1/research/portfolios/${encodeURIComponent(id)}/performance`, { params });
}

/** 账户分析直接按日期读取日终事实。 */
export function queryAccountAnalysis(
  id: string,
  fromDate: string,
  toDate: string,
): Promise<AccountAnalysisReport> {
  return http.get(`/api/v1/research/portfolios/${encodeURIComponent(id)}/account-analysis`, {
    params: { fromDate, toDate },
  });
}
