/** B G1 fixes configuration; CONFIGURED is independent of execution readiness. */
export interface BacktestTaskRequest {
  requestKey: string;
  strategyId: string;
  version: string;
  startDate: string;
  endDate: string;
  initialCapital: string;
  benchmarkCode?: string;
}
export interface BacktestObservation {
  configurationValid: boolean;
  dependenciesAvailable: boolean;
  historicalExecutionReady: false;
  checkedAt: string;
  diagnostics: string[];
  sourceCoverage?: { status: string; evidence?: unknown[] };
  matchesOriginalPlan?: boolean;
}
export interface BacktestValidation {
  plan: Record<string, unknown>;
  observation: BacktestObservation;
}
export interface BacktestTaskView extends BacktestValidation {
  id: string;
  status: 'CONFIGURED' | BacktestAttemptStatus;
  request: BacktestTaskRequest;
  createdAt: string;
}

/** Lists omit large fixed closures and calendars; detail loads one explicit task. */
export type BacktestTaskSummaryView = Pick<
  BacktestTaskView,
  'id' | 'status' | 'request' | 'createdAt'
>;

export type BacktestAttemptStatus =
  | 'QUEUED'
  | 'RUNNING'
  | 'CANCEL_REQUESTED'
  | 'TERMINATING'
  | 'SUCCEEDED'
  | 'FAILED'
  | 'CANCELLED';

/** Task, B attempt, S event and S worker attempt are distinct identities. */
export interface BacktestAttempt {
  id: string;
  taskId: string;
  attemptNo: number;
  status: BacktestAttemptStatus;
  completedDays: number;
  totalDays: number;
  logicalTime: string;
  phase: string;
  accountId: string | null;
  instanceId: string | null;
  currentEventId: string | null;
  returnId: string | null;
  diagnostic: Record<string, unknown>;
  createdAt: string;
  finishedAt: string | null;
}
export interface BacktestEvent {
  id: string;
  sequenceNo: number;
  logicalTime: string;
  phase: string;
  status: string;
  evidence: Record<string, unknown>;
}

/** All monetary/ratio values remain exact server text. */
export interface BacktestMetric {
  status: 'AVAILABLE' | 'UNAVAILABLE';
  value: string | null;
  reason: string | null;
}
export interface BacktestAnalysis {
  id?: string;
  status: 'NOT_FORMED' | 'SUCCEEDED' | 'FAILED';
  taskId?: string;
  attemptId?: string;
  accountId?: string;
  returnId?: string;
  calculationVersion?: string;
  inputDigest?: string;
  diagnostic?: string | null;
  createdAt?: string;
  result?: {
    metrics: Record<string, BacktestMetric>;
    points: Array<Record<string, string | number | null>>;
    benchmark: {
      status: string;
      diagnostic: string | null;
      seriesType: string | null;
      returnBasis: string | null;
      commonDates: string[];
      accountReturn: string | null;
      benchmarkReturn: string | null;
      excessReturn: string | null;
      points: Array<{ tradeDate: string; accountNav: string; benchmarkNav: string }>;
    };
    statistics: {
      fillCount: number;
      sellSampleCount: number;
      grossAmount: string;
      fees: string;
      realizedPnl: string;
      unrealizedPnl: string;
      dividends: string;
      investmentPnl: string;
      reconciliationDifference: string;
      winRate: BacktestMetric;
      profitLossRatio: BacktestMetric;
      sampleBasis: string;
    };
    rules: {
      annualTradingDays: number;
      standardDeviation: string;
      minimumReturns: number;
      riskFreeConfigId: string | null;
      riskFreeDaily: string | null;
      execution: Record<string, unknown>;
    };
  };
}
export type BacktestFactKind = 'orders' | 'fills' | 'ledger' | 'positions' | 'assets';
export interface BacktestFactFilter {
  kind: BacktestFactKind;
  pageNo: number;
  pageSize: number;
  assetCode?: string;
  tradeDate?: string;
  side?: 'BUY' | 'SELL';
}

/** B-06 annotations are mutable; original configuration and analysis remain immutable. */
export interface BacktestResultIdentity {
  taskId: string;
  attemptId: string;
  analysisId: string;
}
export interface BacktestResultSummary {
  taskId: string;
  attemptId: string;
  attemptNo: number;
  status: BacktestAttemptStatus;
  request: BacktestTaskRequest;
  versionId: string;
  analysisId: string | null;
  userLabels: string[];
}
export interface BacktestResultDetail {
  taskId: string;
  attemptId: string;
  configuration: BacktestTaskView;
  attempt: BacktestAttempt;
  analysis: BacktestAnalysis;
  automaticLabels: string[];
  annotation: { revision: number; labels: string[] };
  evidencePath: string;
  notice: string;
}
export interface BacktestResultFilter {
  pageNo: number;
  pageSize: number;
  taskId?: string;
  status?: string;
  strategyId?: string;
  versionId?: string;
  label?: string;
  automaticLabel?: string;
}
export interface BacktestComparison {
  columns: Array<{
    identity: BacktestResultIdentity;
    basis: Record<string, unknown>;
    metrics: Record<string, BacktestMetric>;
    statistics: NonNullable<BacktestAnalysis['result']>['statistics'];
    benchmark: NonNullable<BacktestAnalysis['result']>['benchmark'];
    inputDigest: string;
  }>;
  differences: Array<{ dimension: string; different: boolean }>;
  notice: string;
}
