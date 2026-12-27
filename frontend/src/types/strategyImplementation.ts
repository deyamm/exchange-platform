/** 固定声明中的JSON值；精确DECIMAL保持字符串。 */
export type DeclarationValue =
  | string
  | number
  | boolean
  | null
  | DeclarationValue[]
  | {
      [key: string]: DeclarationValue;
    };

/** S固定参数定义，不允许页面修改。 */
export interface StrategyParameterDefinition {
  code: string;
  name: string;
  type: 'STRING' | 'INTEGER' | 'DECIMAL' | 'BOOLEAN' | 'ENUM' | 'LIST' | 'OBJECT';
  required: boolean;
  missingPolicy: 'REJECT' | 'DEFAULT' | 'OMIT';
  defaultValue?: DeclarationValue;
  [key: string]: DeclarationValue | undefined;
}

/** 显式受信目录身份，从不包含路径或模块入口。 */
export interface StrategyBuiltin {
  implementationCode: string;
  version: string;
}

/** 登记时原检查与后续观测共用结构，均不表示已经运行。 */
export interface StrategyImplementationCheck {
  schemaVersion: number;
  checkerVersion: string;
  declarationStatus: 'PASSED' | 'FAILED' | 'NOT_CHECKED';
  artifactStatus: 'PRESENT' | 'MISSING' | 'DIGEST_MISMATCH';
  dependencyStatus: 'SATISFIED' | 'MISSING' | 'INCOMPATIBLE' | 'NOT_CHECKED';
  diagnostics: { code: string; path: string; message: string }[];
  checkedAt: string;
  executionStatus: 'NOT_INTEGRATED';
}

/** 只读固定版本详情；制品原字节只由服务端保存。 */
export interface StrategyImplementationView extends StrategyBuiltin {
  name: string;
  source: 'BUILTIN' | 'UPLOAD' | 'DEVELOPMENT';
  kind: 'STAGE' | 'COMPLETE';
  stage: 'SELECTION' | 'TIMING' | 'POSITION' | 'EXIT_RISK' | null;
  digest: string;
  declaration: {
    parameters: StrategyParameterDefinition[];
    environments: string[];
    events: string[];
    assetTypes: string[];
    dataDependencies: { code: string; required: boolean; capability: string }[];
    runtimeDependencies: { name: string; version: string }[];
    protocolVersion: string;
    inputContract: string;
    outputContract: string;
    validator: string;
  };
  registrationStatus: 'REGISTERED';
  artifactStatus: StrategyImplementationCheck['artifactStatus'] | 'CLEANED';
  executionStatus: 'NOT_INTEGRATED';
  registrationCheck: StrategyImplementationCheck;
  latestCheck: StrategyImplementationCheck | null;
  createdAt: string;
}

/** The server binds a preview to the original identity, digest and all current reference facts. */
export interface StrategyCleanupPreview {
  id: string;
  code: string;
  version: string;
  digest: string;
  expired: boolean;
  confirmedAt: string | null;
  impact: {
    digest: string;
    canClean: boolean;
    cleaned: boolean;
    blockers: string[];
    implementations: { code: string; version: string; source: string }[];
    templates: { code: string; version: string }[];
    versions: { code: string; version: string; status: string }[];
    drafts: { code: string; status: string }[];
    instances: { id: string; status: string; irreversibleHistory: boolean }[];
    bindings: { accountId: string; active: boolean }[];
    events: { id: string; status: string }[];
    leases: { id: string; status: string }[];
    pendingAdoptions: { id: string; accountId: string; status: string }[];
    portfolios?: Array<{ id: string; versionId: string; status: string; revision: number }>;
    backtestTasks?: Array<{ id: string; versionId: string; status: string }>;
    operations: { id: string; createdAt: string }[];
  };
}
