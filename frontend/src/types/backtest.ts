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
  status: 'CONFIGURED';
  request: BacktestTaskRequest;
  createdAt: string;
}

/** Lists omit large fixed closures and calendars; detail loads one explicit task. */
export type BacktestTaskSummaryView = Pick<
  BacktestTaskView,
  'id' | 'status' | 'request' | 'createdAt'
>;
