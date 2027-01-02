/** P账户来源原分析，精确金额与比率均保留服务端文本。 */
export interface AnalysisMetric {
  status: string;
  value: string | null;
  reason: string | null;
}
export interface AccountAnalysisReport {
  id: string | null;
  portfolioId: string;
  returnId: string | null;
  fromDate: string;
  toDate: string;
  createdAt: string;
  result?: {
    source: 'ACCOUNT';
    sourceStatus: string;
    sourceDiagnostic: string | null;
    accountId: string;
    returnId: string | null;
    fromDate: string;
    toDate: string;
    currency: string;
    points: Array<{
      tradeDate: string;
      snapshotId: string | null;
      status: string;
      nav: string | null;
      dailyReturn: string | null;
      drawdown: string | null;
    }>;
    summary: {
      status: string;
      intervalReturn: string | null;
      intervalInvestmentPnl: string | null;
      intervalNetFlow: string | null;
      diagnostic: string | null;
    };
    metrics: Record<string, AnalysisMetric>;
    benchmark: {
      status: string;
      code: string | null;
      diagnostic: string | null;
      accountReturn: string | null;
      benchmarkReturn: string | null;
      excessReturn: string | null;
      commonDates: string[];
    };
    structure: {
      status: string;
      reason: string | null;
      snapshotId?: string;
      revision?: number;
      accountVersion?: string;
      tradeDate?: string;
      totalAssets?: string;
      cash?: string;
      cashWeight?: AnalysisMetric;
      topWeight?: AnalysisMetric;
      members: Array<{
        assetCode: string;
        assetName: string;
        quantity: string;
        marketValue: string;
        weight: AnalysisMetric;
      }>;
      distributions: Record<
        string,
        Array<{ label: string; count: number; marketValue: string; weight: AnalysisMetric }>
      >;
      classificationDiagnostic?: string;
    };
    contributions: {
      status: string;
      reason: string | null;
      contributionSum?: string;
      investmentPnl?: string;
      externalNetFlow?: string;
      reconciliationDifference?: string;
      reconciled?: boolean;
      feesIncluded?: string;
      feeTreatment?: string;
      assetTypes?: Array<{ label: string; contribution: string }>;
      industries?: Array<{ label: string; contribution: string }>;
      members: Array<{
        assetCode: string;
        beginValue: string;
        endValue: string;
        netInvestmentCash: string;
        feesIncluded: string;
        contribution: string;
        eventIds: string[];
      }>;
    };
    componentMarketPerformance: {
      diagnostic: string;
      daily: Array<{ tradeDate: string; value: AnalysisMetric }>;
      correlation: {
        status: string;
        reason: string | null;
        pairs: Array<{
          left: string;
          right: string;
          sampleCount: number;
          commonDates: string[];
          coefficient: AnalysisMetric;
        }>;
      };
    };
  };
}
