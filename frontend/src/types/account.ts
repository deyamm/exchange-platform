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

export type AccountPage = PageResult<AccountView>;
