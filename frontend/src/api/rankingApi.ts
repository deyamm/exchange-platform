import type { AnalysisViewState } from '/@/types/analysisExecution';
import http from '/@/utils/http';
import type { RankingQueryRequest, RankingResult, RankingSnapshot } from '/@/types/ranking';

export function queryRanking(data: RankingQueryRequest, pageNo = 1, pageSize = 20): Promise<RankingResult> | any {
    return http.post<RankingResult>('/api/v1/analytics/ranking/query', data, { params: { pageNo, pageSize } });
}
export function queryRankingPage(queryId: string, pageNo: number, pageSize: number): Promise<RankingResult> | any {
    return http.get<RankingResult>(`/api/v1/analytics/ranking/queries/${queryId}/rows`, { params: { pageNo, pageSize } });
}
export function saveRankingResult(data: { queryId: string; viewState?: AnalysisViewState }): Promise<RankingSnapshot> | any {
    return http.post<RankingSnapshot>('/api/v1/analytics/ranking/results', data);
}
export function getRankingResult(resultId: string, pageNo = 1, pageSize = 20): Promise<RankingSnapshot> | any {
    return http.get<RankingSnapshot>(`/api/v1/analytics/ranking/results/${resultId}`, { params: { pageNo, pageSize } });
}
