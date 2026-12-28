import type { StructureMetric } from './structure';

/** P理论比例均为18位文本；图形转换仅用于展示。 */
export interface PerformanceRequest {
  fromDate: string;
  toDate: string;
  endSnapshotId?: string;
}
export interface PerformancePoint {
  tradeDate: string;
  snapshotId: string;
  revision: number;
  current: boolean;
  configurationId: string;
  previousSnapshotId: string | null;
  previousDate: string;
  previousNetValue: string;
  nav: string;
  dailyReturn: string;
  equalNav: string;
  equalReturn: string | null;
  equalObservation: boolean;
  drawdown: string | null;
  equalDrawdown: string | null;
  linked: boolean;
}
export interface PerformanceSummary {
  status: 'AVAILABLE' | 'UNAVAILABLE';
  validSamples: number;
  diagnostic: string | null;
  metrics: Record<string, StructureMetric>;
}
export interface ContributionDay {
  tradeDate: string;
  snapshotId: string;
  revision: number;
  configurationId: string;
  components: {
    assetCode: string;
    assetName: string;
    beginValue: string;
    endValue: string;
    dailyReturn: string;
    dailyContribution: string;
    linkedContribution: string;
    industry: string;
    assetType: string;
  }[];
  contribution: string;
  netChange: string;
  difference: string;
  cashContribution: string;
}
export interface PortfolioPerformanceResult {
  schemaVersion: 1;
  calculationVersion: 'p-performance-v1';
  portfolioId: string;
  source: 'INDEPENDENT';
  fromDate: string;
  toDate: string;
  endSnapshotId: string | null;
  rules: {
    baselineDate: string | null;
    baselineSnapshotId: string | null;
    baselineNetValue: string | null;
    baselineEqualNetValue: string | null;
    expectedDates: string[];
    missingDates: string[];
    riskFreeConfigId: string | null;
    riskFreeDaily: string | null;
  };
  weighted: PerformanceSummary;
  equal: PerformanceSummary;
  points: PerformancePoint[];
  benchmark: {
    status: string;
    code: string | null;
    diagnostic: string | null;
    seriesType: string | null;
    returnBasis: string | null;
    commonDates: string[];
    excludedDates: string[];
    points: { tradeDate: string; portfolioNav: string; benchmarkNav: string }[];
    portfolioReturn: string | null;
    benchmarkReturn: string | null;
    excessReturn: string | null;
  };
  contributions: {
    status: string;
    days: ContributionDay[];
    members: { assetCode: string; contribution: string }[];
    industries: { label: string; contribution: string }[];
    assetTypes: { label: string; contribution: string }[];
    cashContribution: string;
    sum: StructureMetric;
    intervalReturn: StructureMetric;
    difference: StructureMetric;
  };
  diagnostics: string[];
}
export interface PortfolioPerformanceReport {
  id: string;
  portfolioId: string;
  eventId: string;
  fromDate: string;
  toDate: string;
  endSnapshotId: string | null;
  createdAt: string;
  result?: PortfolioPerformanceResult;
}
