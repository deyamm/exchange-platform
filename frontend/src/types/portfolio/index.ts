import type { PageResult } from '/@/types/common';

/** G1组合主档公开字段；净值/成员在后续阶段有事实后再补接。 */
export type MarketAssetType = 'STOCK' | 'INDEX' | 'FUTURE' | 'FUND' | 'BOND';
export type PortfolioStatus = 'DRAFT' | 'ARCHIVED';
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
