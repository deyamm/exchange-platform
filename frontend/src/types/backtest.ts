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
