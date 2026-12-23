import type { PageResult } from '/@/types/common';

/** H账户视图：现金、冻结和份额均以十进制文本交换。 */
export interface AccountView {
  id: string;
  code: string;
  name: string;
  description: string | null;
  accountType: 'DAILY' | 'HISTORICAL';
  managementMode: 'CUSTOM' | 'STRATEGY';
  status: 'ENABLED' | 'DISABLED';
  currency: 'CNY';
  initialCash: string;
  cash: string;
  available: string;
  frozen: string;
  shares: string;
  segment: number;
  valuationKind: string;
  securitiesDiagnostic: string | null;
  version: number;
  benchmark: { targetType: 'INDEX'; targetCode: string; targetName: string } | null;
  businessTime: string;
}

export interface AccountLedgerView {
  id: string;
  eventId: string;
  eventType: string;
  relatedId: string | null;
  reason: string;
  cashDelta: string;
  frozenDelta: string;
  cashBefore: string;
  cashAfter: string;
  sharesBefore: string;
  sharesAfter: string;
  segment: number;
  businessTime: string;
  calculationJson: string | null;
}

export interface AccountReconciliationView {
  cash: string;
  ledgerCash: string;
  frozen: string;
  ledgerFrozen: string;
  reserved: string;
  consistent: boolean;
}

export interface AccountOrderPreviewView {
  assetCode: string;
  assetName: string;
  side: 'BUY' | 'SELL';
  quantity: string;
  effectiveDate: string;
  referencePrice: string;
  fee: string;
  requiredCash: string;
  availableCash: string;
  availableQuantity: string;
  fingerprint: string;
}
export interface AccountOrderView {
  id: string;
  eventId: string;
  assetCode: string;
  assetName: string;
  side: 'BUY' | 'SELL';
  quantity: string;
  status: 'PENDING' | 'FILLED' | 'REJECTED' | 'CANCELLED';
  effectiveDate: string;
  referencePrice: string;
  fee: string;
  reservedCash: string;
  diagnostic: string | null;
  submittedAt: string;
  processedAt: string | null;
}
export interface AccountPositionView {
  assetCode: string;
  assetName: string;
  quantity: string;
  availableQuantity: string;
  averageCost: string;
  remainingCost: string;
  realizedPnl: string;
  fees: string;
  marketPrice: string | null;
  marketValue: string | null;
  unrealizedPnl: string | null;
  valuationDate: string | null;
  valuationStatus: string;
}
export interface AccountCorporateActionView {
  id: string;
  assetCode: string;
  sourceKey: string;
  exDate: string;
  sourceJson: string;
  resultJson: string;
  appliedAt: string;
}

export type AccountPage = PageResult<AccountView>;

/** H日终原事实，修订状态与金额分开呈现。 */
export interface AccountSnapshotView {
  id: string;
  tradeDate: string;
  revision: number;
  previousId: string | null;
  reason: string;
  accountVersion: number;
  cash: string;
  frozen: string;
  marketValue: string;
  totalAssets: string;
  formedAt: string;
  status: 'VALID' | 'SUPERSEDED' | 'INVALIDATED';
  invalidatedBy: string | null;
  basisJson: string | null;
  positions: {
    assetCode: string; assetName: string; quantity: string; frozenQuantity: string;
    averageCost: string; price: string; marketValue: string; sourceDate: string;
    valuationStatus: string; evidenceJson: string;
  }[];
}
