import http from '/@/utils/http';
import type { AnalysisHistoryRecord, AnalysisResultType } from '/@/types/analysisExecution';

export function getRecentAnalysisResults(resultType: AnalysisResultType): Promise<AnalysisHistoryRecord[]> {
    return http.get<AnalysisHistoryRecord[], AnalysisHistoryRecord[]>('/api/v1/analytics/analysis/results', { params: { resultType } });
}
