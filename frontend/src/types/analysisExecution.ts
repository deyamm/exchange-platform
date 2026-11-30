export interface AnalysisViewState { pageSize?: number; sortMetricCode?: string; sortDirection?: 'ASC' | 'DESC' | ''; }
export interface AnalysisExecutionContext<Q = any> {
    schemaVersion: number;
    executionId?: string;
    request: Q;
    executedAt?: string;
    displayMetadata: { metrics?: Record<string, any>; targetType?: string; targetScope?: any; scopeName?: string; scopeOptions?: any };
    resolvedScope?: { count?: number; targetCodes?: string[] };
    trust?: 'VERIFIED' | 'LEGACY_UNVERIFIED';
    sourceResultId?: string;
}
