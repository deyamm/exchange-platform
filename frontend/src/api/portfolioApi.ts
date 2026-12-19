import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type { Portfolio, PortfolioQuery, PortfolioSaveRequest, PortfolioStatus } from '/@/types/portfolio';

/** 研究组合主档接口，沿用统一 HTTP 响应解包。 */
const base = '/api/v1/research/portfolios';

/** 查询当前筛选条件下的稳定分页列表。 */
export const queryPortfolios = (params: PortfolioQuery): Promise<PageResult<Portfolio>> =>
	http.get<PageResult<Portfolio>, PageResult<Portfolio>>(base, { params });

/** 读取主档详情及用于后续更新的 revision。 */
export const getPortfolio = (id: number): Promise<Portfolio> => http.get<Portfolio, Portfolio>(`${base}/${id}`);

/** 创建研究主档，不提交策略或账户关联。 */
export const createPortfolio = (data: PortfolioSaveRequest): Promise<Portfolio> =>
	http.post<Portfolio, Portfolio>(base, data);

/** 完整更新主档，可选字段的空值表示清空。 */
export const updatePortfolio = (id: number, data: PortfolioSaveRequest): Promise<Portfolio> =>
	http.put<Portfolio, Portfolio>(`${base}/${id}`, data);

/** 使用读取时的 revision 启停，避免覆盖并发编辑。 */
export const setPortfolioStatus = (id: number, status: PortfolioStatus, revision: number): Promise<Portfolio> =>
	http.put<Portfolio, Portfolio>(`${base}/${id}/status`, { status, revision });
