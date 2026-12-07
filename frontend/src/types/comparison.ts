import type { MetricExpression } from './metricAnalysis';
/** 每个对比项目只有一个独立表达式，展示长度保存在表达式中。 */
export interface ComparisonRow {
	rowId: string;
	expression: MetricExpression;
}
import type { AnalysisExecutionContext, AnalysisViewState } from './analysisExecution';
import type { TargetType } from './targetScope';

export interface ComparisonQueryRequest {
	targetType: TargetType;
	targetCodes: string[];
	rows: ComparisonRow[];
	schemaVersion: 2;
	asOfTime: string | null;
}
export interface ComparisonTarget {
	targetCode: string;
	targetName: string;
}
export interface ComparisonMetricRow {
	rowId: string;
	metricCode: string;
	metricName: string;
	unit?: string;
	values: Record<string, unknown | null>;
	analysis?: Record<string, any>;
	periodKey?: string;
	details?: Record<string, Record<string, any>>;
	dataTimes?: Record<string, string | null>;
}
export interface ComparisonResult {
	queryId?: string;
	execution?: AnalysisExecutionContext<ComparisonQueryRequest>;
	targetType: TargetType;
	targets: ComparisonTarget[];
	rows: ComparisonMetricRow[];
}
export interface ComparisonSnapshot {
	resultId: string;
	schemaVersion?: number;
	savedAt?: string;
	trust?: string;
	viewState?: AnalysisViewState;
	execution?: AnalysisExecutionContext<ComparisonQueryRequest>;
	executedAt: string;
	request: ComparisonQueryRequest;
	result: ComparisonResult;
}
