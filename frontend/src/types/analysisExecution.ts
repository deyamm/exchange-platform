export interface AnalysisViewState {
	pageSize?: number;
	sortMetricCode?: string;
	sortDirection?: 'ASC' | 'DESC' | '';
}

/** 固定已执行参数与显示元数据，分页和历史恢复都引用同次执行上下文。 */
export interface AnalysisExecutionContext<Q = any> {
	schemaVersion: number;
	executionId?: string;
	request: Q;
	executedAt?: string;
	displayMetadata: { metrics?: Record<string, any>; metadata?: Record<string, any>; targetType?: string; targetScope?: any; scopeName?: string; scopeOptions?: any };
	resolvedScope?: { count?: number; targetCodes?: string[] };
	trust?: 'VERIFIED';
	sourceResultId?: string;
}

export type AnalysisResultType = 'FILTERING' | 'RANKING' | 'COMPARISON';
export interface AnalysisHistoryRecord {
	resultId: string;
	executedAt?: string;
	savedAt?: string;
	request: any;
	displayMetadata?: AnalysisExecutionContext['displayMetadata'];
	scopeCount?: number;
	resultCount: number;
}
