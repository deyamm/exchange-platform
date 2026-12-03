import type { AnalysisExecutionContext, AnalysisViewState } from './analysisExecution';
import type { TargetScope, TargetScopeOptions, TargetType } from '/@/types/targetScope';

/** 条件组内、组与组之间共用的有限逻辑连接符；本期不构建递归表达式树。 */
export type LogicOperator = 'AND' | 'OR';
export type MetricConditionOperator = 'EQ' | 'NE' | 'GT' | 'GTE' | 'LT' | 'LTE' | 'IN' | 'NOT_IN' | 'IS_NULL' | 'IS_NOT_NULL';
export type SortDirection = 'ASC' | 'DESC';

export type MetricCondition = import('./metricAnalysis').TemporalCondition;

export interface MetricConditionGroup {
    conditions: MetricCondition[];
}

export interface EditableCondition {
    id: string;
    metricCode: string;
    definition: import('./metricAnalysis').TemporalCondition;
    operator: MetricConditionOperator;
    value: string;
    /** Retain typed historical operands until the user changes their editor value. */
    restoredOperand?: { text: string; operator: MetricConditionOperator; value: unknown };
    nextOperator: LogicOperator;
}

export interface EditableGroup {
    id: string;
    conditions: EditableCondition[];
}

/** 提交给服务端的筛选协议；不包含 datasetCode、fieldCode 和物理字段。 */
export interface ScreeningQueryRequest {
    schemaVersion: 2;
    detailLevel: 'SUMMARY' | 'FULL';
    endPeriod?: string | null;
    targetType: TargetType;
    targetScope: TargetScope;
    asOfTime: string | null;
    conditionGroups: MetricConditionGroup[];
    groupOperator: LogicOperator;
    sortMetricCode?: string;
    sortDirection?: SortDirection;
}

export interface ScreeningResultRow {
    targetCode: string;
    targetName: string;
    expressionValues: Record<string, unknown | null>;
    analysis?: Record<string, any>;
}

export interface ScreeningResult { execution?: AnalysisExecutionContext<ScreeningQueryRequest>;
    queryId?: string;
    pageNo?: number;
    pageSize?: number;
    total: number;
    rows: ScreeningResultRow[];
}

/** 选择器可直接复用的服务端主数据；当前 targetType 不支持的数组为空。 */
export type ScreeningScopeOptions = TargetScopeOptions;

/** 结果快照保留当时已执行的条件和指标值，回看时不会重新计算。 */
export interface SavedScreeningSnapshot {
    resultId: string; schemaVersion?: number; savedAt?: string; trust?: string; viewState?: AnalysisViewState; execution?: AnalysisExecutionContext<ScreeningQueryRequest>;
    executedAt: string;
    request: ScreeningQueryRequest;
    result: ScreeningResult;
}

/** 服务端持久化的结果快照；读取该对象不会重新请求当前最新指标。 */
export interface ScreeningSnapshot extends SavedScreeningSnapshot {}
