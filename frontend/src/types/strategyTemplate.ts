import type { StrategyParameterDefinition } from '/@/types/strategyImplementation';

export interface StrategyTemplateBuiltin {
  templateCode: string;
  version: string;
}
export interface StrategyTemplateView extends StrategyTemplateBuiltin {
  name: string;
  description: string;
  kind: 'STAGE' | 'COMPLETE';
  stage: 'SELECTION' | 'TIMING' | 'POSITION' | 'EXIT_RISK' | null;
  source: 'BUILTIN' | 'UPLOAD' | 'DEVELOPMENT';
  parameters: StrategyParameterDefinition[];
  capabilities: Record<string, unknown>;
  implementationCode: string;
  implementationVersion: string;
  implementationDigest: string;
  availability: 'REFERENCEABLE' | 'UNAVAILABLE';
  diagnostic: string;
  createdAt: string;
}
