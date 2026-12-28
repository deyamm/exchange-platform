/** P-05比率为十进制文本；不可用不以0代替。 */
export interface StructureMetric {
  status: 'AVAILABLE' | 'UNAVAILABLE';
  value: string | null;
  reason: string | null;
}

export interface StructureBucket {
  label: string;
  count: number;
  countRatio: StructureMetric;
  configuredWeight: StructureMetric;
  currentWeight: StructureMetric;
  coverage: 'UNKNOWN' | 'AVAILABLE';
}

export interface StructureMember {
  assetCode: string;
  assetName: string;
  assetType: string[];
  market: string[];
  industry: string[];
  board: string[];
  configuredWeight: StructureMetric;
  currentWeight: StructureMetric;
  deviation: StructureMetric;
  classificationEvidence: string;
}

export interface PortfolioStructureRequest {
  asOfDate: string;
  fromDate: string;
  toDate: string;
  weightBasis: 'TOTAL' | 'SECURITIES';
  topN: number;
}

export interface PortfolioStructureResult extends Omit<PortfolioStructureRequest, 'topN'> {
  schemaVersion: 1;
  calculationVersion: 'p-structure-v1';
  portfolioId: string;
  source: 'INDEPENDENT';
  configurationId: string;
  effectiveDate: string;
  snapshotId: string | null;
  snapshotRevision: number | null;
  rules: {
    countDenominator: number;
    cashCounted: false;
    configuredDenominator: string;
    currentDenominator: string | null;
    boardOverlap: true;
  };
  members: StructureMember[];
  cash: { configuredWeight: string; currentWeight: StructureMetric; basis: 'TOTAL' };
  distributions: Record<'assetType' | 'market' | 'industry' | 'board', StructureBucket[]>;
  concentration: {
    status: 'AVAILABLE' | 'UNAVAILABLE';
    reason: string | null;
    topN: number;
    rankedMembers: StructureMember[];
    topWeight: StructureMetric;
    industries: StructureBucket[];
  };
  correlation: {
    status: 'AVAILABLE' | 'UNAVAILABLE';
    reason: string | null;
    expectedDates: string[];
    missingSnapshotDates: string[];
    seriesBasis: 'P-04_NORMAL_DAILY_RETURN';
    snapshots: Array<{
      snapshotId: string;
      revision: number;
      tradeDate: string;
      configurationId: string;
    }>;
    pairs: Array<{
      left: string;
      right: string;
      sampleCount: number;
      commonDates: string[];
      excludedDates: string[];
      coverage: 'PARTIAL' | 'COMPLETE';
      coefficient: StructureMetric;
    }>;
  };
  diagnostics: string[];
}
