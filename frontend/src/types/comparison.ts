import type { MetricExpression, TemporalCondition } from './metricAnalysis';
/** rowId 标识显示行；VALUE 使用 expression，CONDITION 使用 condition。 */
export interface ComparisonRow {
	rowId: string;
	rowType: 'VALUE' | 'CONDITION';
	expression?: MetricExpression;
	condition?: TemporalCondition;
}
import type { AnalysisExecutionContext, AnalysisViewState } from './analysisExecution';
import type { TargetType } from './targetScope';

export interface ComparisonQueryRequest {
	targetType: TargetType;
	targetCodes: string[];
	rows: ComparisonRow[];
	schemaVersion: 2;
	detailLevel: 'SUMMARY' | 'FULL';
	endPeriod?: string | null;
	asOfTime: string | null;
}
export interface ComparisonTarget {
	targetCode: string;
	targetName: string;
}
export interface ComparisonMetricRow {
	rowId: string;
	rowType: 'VALUE' | 'CONDITION';
	metricCode: string;
	metricName: string;
	unit?: string;
	values: Record<string, unknown | null>;
	analysis?: Record<string, any>;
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
