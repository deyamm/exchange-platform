import type { StrategyTemplateView } from '/@/types/strategyTemplate';

export interface StrategyDraftReference {
  templateCode: string;
  version: string;
  values: Record<string, unknown>;
}
export interface StrategyEvents {
  [event: string]: { unit: 'TRADING_DAY'; interval: number };
}
export type StrategyDraft =
  | {
      mode: 'STAGE';
      stages: Record<string, StrategyDraftReference | null>;
      events?: StrategyEvents;
    }
  | { mode: 'COMPLETE'; template: StrategyDraftReference | null; events?: StrategyEvents };
export interface StrategyView {
  id: string;
  code: string;
  name: string;
  description: string;
  styleTags: string[];
  methodTags: string[];
  status: 'ACTIVE' | 'INACTIVE';
  mode: 'STAGE' | 'COMPLETE';
  revision: number;
  draft: StrategyDraft;
  validation: string[];
  references: Record<string, StrategyTemplateView>;
  updatedAt: string;
}
export interface StrategySaveRequest {
  code: string;
  name: string;
  description: string;
  styleTags: string[];
  methodTags: string[];
  draft: StrategyDraft;
  expectedRevision?: number;
}

/** 参数编辑器的字段级校验反馈。 */
export interface ParameterIssue {
  path: string;
  message: string;
  missing: boolean;
}
