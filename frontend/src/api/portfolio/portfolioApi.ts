import http from '/@/utils/http'
import type { PageResult } from '/@/types/common'
import type { PortfolioAssetCapability, PortfolioPage, PortfolioSaveRequest, PortfolioView } from '/@/types/portfolio'

/** 拉取服务端决定的组合资产能力。 */
export function queryPortfolioCapabilities(): Promise<PortfolioAssetCapability[]> {
    return http.get('/api/v1/research/portfolios/capabilities')
}

/** 查询有界主档分页。 */
export function queryPortfolioPage(params: Record<string, string | number | undefined>): Promise<PortfolioPage> {
    return http.get('/api/v1/research/portfolios', { params })
}

/** 读取稳定身份对应的主档。 */
export function getPortfolio(id: string): Promise<PortfolioView> {
    return http.get(`/api/v1/research/portfolios/${encodeURIComponent(id)}`)
}

/** 创建独立自定义草稿。 */
export function createPortfolio(request: PortfolioSaveRequest): Promise<PortfolioView> {
    return http.post('/api/v1/research/portfolios', request)
}

/** 按版本全量替换可编辑基础字段。 */
export function updatePortfolio(id: string, request: PortfolioSaveRequest & { version: number }): Promise<PortfolioView> {
    return http.put(`/api/v1/research/portfolios/${encodeURIComponent(id)}`, request)
}

/** 复制主档产生新身份。 */
export function copyPortfolio(id: string, request: { code: string; name: string; version: number }): Promise<PortfolioView> {
    return http.post(`/api/v1/research/portfolios/${encodeURIComponent(id)}/copy`, request)
}

/** 归档未发布主档。 */
export function archivePortfolio(id: string, version: number): Promise<PortfolioView> {
    return http.post(`/api/v1/research/portfolios/${encodeURIComponent(id)}/archive`, { version })
}

/** 删除未发布主档。 */
export function deletePortfolio(id: string, version: number): Promise<void> {
    return http.delete(`/api/v1/research/portfolios/${encodeURIComponent(id)}`, { params: { version } })
}

/** 指数候选仅来自A已发布市场主数据。 */
export function searchPortfolioBenchmarks(keyword: string): Promise<Array<{ targetCode: string; targetName: string }>> {
    return http.post('/api/v1/analytics/master-data/search', {
        typeCode: 'MARKET_ASSET_INDEX', keywords: keyword, keywordFields: ['assetCode', 'assetName'],
        orderBy: 'assetCode', ascending: true, pageNo: 1, pageSize: 20,
    }).then((page: PageResult<Record<string, unknown>>) => page.records.map((row) => ({
        targetCode: String(row.assetCode), targetName: String(row.assetName || row.assetCode),
    })))
}
