import type { PageResult } from '/@/types/common';

/** G1组合主档公开字段；净值/成员在后续阶段有事实后再补接。 */
export type MarketAssetType = 'STOCK' | 'INDEX' | 'FUTURE' | 'FUND' | 'BOND';
export type PortfolioStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED';
export type PortfolioMemberAssetType = 'STOCK' | 'INDEX';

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
  portfolioType: 'CUSTOM';
  source: 'INDEPENDENT';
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
