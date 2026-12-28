/** Original S fact queries keep logical, worker and environment identities separate. */
export type RuntimeKind = 'instances' | 'events' | 'runs' | 'decisions';
export interface RuntimeQuery {
  strategyId?: string;
  version?: string;
  instanceId?: string;
  eventId?: string;
  status?: string;
  from?: string;
  until?: string;
  pageNo: number;
  pageSize: number;
}
export interface RuntimeRow {
  id: string;
  instanceId: string;
  strategyId: string;
  versionId: string;
  version: string;
  environment: string;
  executionObjectId: string;
  environmentAttemptId: string;
  eventId: string | null;
  eventType: string | null;
  logicalTime: string | null;
  status: string;
  attemptNo: number | null;
  attemptCount: number | null;
  runId: string | null;
  decisionId: string | null;
  recordedAt: string;
  finishedAt: string | null;
}
export interface RuntimeInstance {
  id: string;
  strategyId: string;
  versionId: string;
  version: string;
  environment: string;
  executionObjectId: string;
  environmentAttemptId: string;
  arrangement: Record<string, string>;
  status: string;
  revision: number;
}
export interface RuntimeDetail {
  record: RuntimeRow;
  instance: RuntimeInstance;
  productControlsSupported: boolean;
  publication: Record<string, unknown> | null;
  identity: Record<string, unknown> | null;
  event: Record<string, unknown> | null;
  investmentState: Record<string, unknown> | null;
  priorState: Record<string, unknown> | null;
  plan: Record<string, unknown> | null;
  result: Record<string, unknown> | null;
  diagnostic: unknown;
  planAvailability: 'RETAINED' | 'NOT_RETAINED';
  resultAvailability: 'RETAINED' | 'NOT_RETAINED';
}
export interface RuntimeFeedback {
  status: 'NOT_CONNECTED' | 'AWAITING_FEEDBACK' | 'AVAILABLE';
  records: Array<{
    source: string;
    feedbackId: string;
    revision: number;
    decisionId: string;
    instanceId: string;
    environment: string;
    executionObjectId: string;
    environmentAttemptId: string;
    adoptionStatus: string;
    executionStatus: string;
    effectiveAt: string | null;
    reason: string | null;
    references: Array<{ kind: string; id: string }>;
  }>;
}
export interface RuntimeOverview {
  instances: Record<string, number>;
  events: Record<string, number>;
  runs: Record<string, number>;
  decisions: Record<string, number>;
  recentEvents: RuntimeRow[];
  recentDecisions: RuntimeRow[];
}

/** Exact environment identity is reconstructed from the original decision on the server. */
export interface RuntimeReference {
  kind: string;
  id: string;
}
export interface RuntimeEnvironmentEvidence {
  scope: {
    decisionId: string;
    instanceId: string;
    environment: string;
    executionObjectId: string;
    environmentAttemptId: string;
  };
  basis: string;
  temporalRole: 'ORIGINAL' | 'CURRENT_SAVED_PROJECTION';
  kind: string;
  referenceId: string;
  data: Record<string, unknown> | null;
  comparison?: {
    status: 'UNKNOWN' | 'AVAILABLE';
    reason: string;
    unit: string;
    asOf?: string;
    rows?: Array<{
      assetCode: string;
      targetWeight: string;
      actualWeight: string;
      difference: string;
    }>;
  };
}

/** Original inclusive interval; ownership is broader than one selected decision. */
export interface RuntimeAnalysisReference extends RuntimeReference {
  fromDate: string;
  toDate: string;
  attribution: string;
}
