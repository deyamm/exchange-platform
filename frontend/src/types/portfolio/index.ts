import type { PageResult } from '/@/types/common';

/** G1组合主档公开字段；净值/成员在后续阶段有事实后再补接。 */
export type MarketAssetType = 'STOCK' | 'INDEX' | 'FUTURE' | 'FUND' | 'BOND';
export type PortfolioStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED' | 'ENABLED' | 'DISABLED';
export type PortfolioMemberAssetType = 'STOCK' | 'INDEX';

/** P原快照的Decimal值均为归一比例/净值文本。 */
export interface PortfolioValuationResult {
  tradeDate: string;
  previousDate: string;
  configurationId: string;
  netValue: string;
  dailyReturn: string;
  cashValue: string;
  cashWeight: string;
  equalNetValue: string;
  equalReturn: string | null;
  equalObservation: boolean;
  members: Array<{
    assetCode: string;
    assetName: string;
    configuredWeight: string;
    currentWeight: string;
    beginValue: string;
    endValue: string;
    referencePrice: string;
    close: string;
    dailyReturn: string;
  }>;
  evidence: Record<string, unknown>;
}

/** 历史修订失效仍可按原身份回看。 */
export interface PortfolioSnapshot {
  id: string;
  tradeDate: string;
  revision: number;
  configurationId: string;
  previousSnapshotId: string | null;
  revisesSnapshotId: string | null;
  valid: boolean;
  invalidatedBy: string | null;
  revisionReason: string | null;
  createdAt: string;
  result: PortfolioValuationResult;
}

export interface PortfolioValuationState {
  latest: PortfolioSnapshot | null;
  history: PageResult<PortfolioSnapshot>;
  lastAttempt: {
    throughDate: string;
    finishedAt: string;
    calculatedDays: number;
    complete: boolean;
    diagnostic: string | null;
  } | null;
}

/** Decimal字段用字符串往返，避免浏览器Number舍入后写回。 */
export interface PortfolioDraftMember {
  assetType: PortfolioMemberAssetType;
  assetCode: string;
  assetName: string;
  weightPercent: string;
  orderIndex: number;
}

export interface PortfolioDraftView {
  version: number;
  members: PortfolioDraftMember[];
  totalWeightPercent: string;
  cashWeightPercent: string | null;
  validForSubmission: boolean;
  validationErrors: string[];
}

export interface PortfolioBenchmark {
  targetType: 'INDEX';
  targetCode: string;
  targetName: string;
}

export interface PortfolioView {
  id: string;
  code: string;
  name: string;
  description: string | null;
  portfolioType: 'CUSTOM' | 'STRATEGY';
  strategyId: string | null;
  strategyVersion: string | null;
  strategyVersionId: string | null;
  source: 'INDEPENDENT' | 'ACCOUNT';
  accountId: string | null;
  assetTypes: MarketAssetType[];
  calculationProperty: 'TRADABLE' | 'INDICATOR' | null;
  benchmark: PortfolioBenchmark | null;
  status: PortfolioStatus;
  fixedAssetType: PortfolioMemberAssetType | null;
  version: number;
  memberCount: number;
  latestNavDate: string | null;
  netValue: string | null;
  returnRate: string | null;
  valuationUnavailableReason: string | null;
  capabilities: { canEdit: boolean; canCopy: boolean; canArchive: boolean; canDelete: boolean };
  createdAt: string;
  updatedAt: string;
}

export interface PortfolioAssetCapability {
  assetType: MarketAssetType;
  displayName: string;
  calculationProperty: 'TRADABLE' | 'INDICATOR';
  portfolioSupported: boolean;
  reason: string | null;
}

export interface PortfolioSaveRequest {
  code: string;
  name: string;
  description: string | null;
  assetTypes: MarketAssetType[];
  benchmark: PortfolioBenchmark | null;
  version?: number;
  portfolioType?: 'CUSTOM' | 'STRATEGY';
  source?: 'INDEPENDENT';
  strategyId?: string | null;
  strategyVersion?: string | null;
}

export type PortfolioPage = PageResult<PortfolioView>;

/** 冻结配置的原记录，不含估值当前权重或假净值。 */
export interface PortfolioConfigurationView {
  id: string;
  sourceVersion: number;
  assetType: PortfolioMemberAssetType;
  submittedAt: string;
  effectiveDate: string;
  effectiveAt: string;
  status: 'PENDING' | 'EFFECTIVE' | 'HISTORICAL' | 'REPLACED' | 'CANCELLED';
  endedAt: string | null;
  replacedBy: string | null;
  validFrom: string | null;
  validUntilExclusive: string | null;
  members: PortfolioDraftMember[];
  cashWeightPercent: string | null;
  canCancel: boolean;
}

export interface PortfolioConfigurationStateView {
  version: number;
  asOf: string;
  fixedAssetType: PortfolioMemberAssetType | null;
  initialNetValue: string | null;
  firstEffectiveDate: string | null;
  archivedAt: string | null;
  valuationCutoffDate: string | null;
  effective: PortfolioConfigurationView | null;
  pending: PortfolioConfigurationView[];
  history: PortfolioConfigurationView[];
  historyTotal: number;
  pageNo: number;
  pageSize: number;
}

/** Original version data is readable independently of execution availability. */
export interface PortfolioStrategyView {
  fixed: import('/@/api/strategy/versionApi').StrategyVersionView;
  strategyStatus: string;
  artifactsRetained: boolean;
  diagnostic: string;
}

/** P original processing is separate from S calculation status and daily NAVs. */
export interface PortfolioAdoption {
  id: string;
  portfolioId: string;
  instanceId: string;
  decisionId: string;
  adoptionStatus: 'ADOPTED' | 'REJECTED' | 'NO_ACTION';
  executionStatus: string;
  reason: string;
  configurationId: string | null;
  stateId: string | null;
  effectiveDate?: string;
  snapshotId?: string;
  replacedBy?: string | null;
}

/** H-owned originals and current ledger use distinct dates and identities. */
export interface AccountPortfolioSource {
  account: import('/@/types/account').AccountView;
  strategyId: string | null;
  strategyVersion: string | null;
  strategyVersionId: string | null;
  memberCount: number;
  latestSnapshot: import('/@/types/account').AccountSnapshotView | null;
  netValue: string | null;
  returnRate: string | null;
  returnId: string | null;
  valuationUnavailableReason: string | null;
  createdAt: string;
  updatedAt: string;
}

/** Ratios are normalized decimal text; missing prices are never represented by zero. */
export interface AccountPortfolioDetail {
  source: AccountPortfolioSource;
  positions: PageResult<{
    assetCode: string;
    assetName: string;
    quantity: string;
    frozenQuantity: string;
    averageCost: string;
    remainingCost: string;
    realizedPnl: string;
    fees: string;
    marketValue: string | null;
    weight: string | null;
  }>;
  currentTotalAssets: string | null;
  currentCashWeight: string | null;
  valuationDate: string | null;
  diagnostic: string;
}
