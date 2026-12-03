import type { AnalysisExecutionContext, AnalysisViewState } from './analysisExecution';
import type { TargetScope, TargetType } from './targetScope';

export type RankingDirection = 'ASC' | 'DESC';
/** 按表达式实例排序，允许同指标的多个窗口作为不同排序键；数组顺序即优先级。 */
export interface RankingRule {
	expression: import('./metricAnalysis').MetricExpression;
	sortDirection: RankingDirection;
	priority: number;
}
export interface RankingQueryRequest {
	schemaVersion: 2;
	detailLevel: 'SUMMARY' | 'FULL';
	endPeriod?: string | null;
	conditionGroups: import('./screening').MetricConditionGroup[];
	groupOperator: 'AND' | 'OR';
	targetType: TargetType;
	targetScope: TargetScope;
	asOfTime: string | null;
	rankingRules: RankingRule[];
	topN: number;
}
export interface RankingResultRow {
	rank: number;
	targetCode: string;
	targetName: string;
	/** 按表达式实例 ID 保存结果，避免同指标不同窗口互相覆盖。 */
	expressionValues: Record<string, unknown | null>;
	analysis?: Record<string, any>;
}
/** total 为 Top N 截取后的实际条数，rows 仅包含当前页。 */
export interface RankingResult {
	execution?: AnalysisExecutionContext<RankingQueryRequest>;
	queryId?: string;
	pageNo?: number;
	pageSize?: number;
	total: number;
	rows: RankingResultRow[];
}
export interface RankingSnapshot {
	resultId: string;
	schemaVersion?: number;
	savedAt?: string;
	trust?: string;
	viewState?: AnalysisViewState;
	execution?: AnalysisExecutionContext<RankingQueryRequest>;
	executedAt: string;
	request: RankingQueryRequest;
	result: RankingResult;
}
