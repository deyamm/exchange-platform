import type { ResolvedAllocationScope } from './assetAllocation';

/** 页面只收集手工选择和十进制依据，范围/约束/行业由服务端确认。 */
export interface PortfolioBuildRequest {
	allocationRevision: number;
	mode: 'ABSOLUTE' | 'RELATIVE' | 'EQUAL';
	exposure: string;
	selected: { targetType: 'STOCK'; code: string; basis?: string }[];
}
export interface WeightCheck {
	rule: string;
	subject: string;
	passed: boolean;
	actual: string;
	expected: string;
}
export interface PortfolioBuildPreview {
	previewId: string;
	portfolioId: number;
	allocationRevision: number;
	masterRevision: number;
	baseTargetGeneration: number;
	createdAt: string;
	expiresAt: string;
	resolvedScope: ResolvedAllocationScope;
	calculation: {
		result: {
			algorithmVersion: string;
			status: 'SUCCESS' | 'INVALID_INPUT' | 'CONSTRAINT_FAILED' | 'PRECISION_FAILED';
			targets: { code: string; weight: string | null; exactNumerator: string; exactDenominator: string; industry: { code: string } | null }[];
			stockWeight: string | null;
			cashWeight: string | null;
			exactStockWeight: string | null;
			exactCashWeight: string | null;
			checks: WeightCheck[];
		};
		industryEvidence: { source: string; resolvedAt: string; members: { code: string; status: string }[] };
	};
}
export interface PortfolioBuildConfirmation {
	targetId: number;
	previewId: string;
	portfolioId: number;
	assetConfigVersion: number;
	buildConfigVersion: number;
	generation: number;
	confirmedAt: string;
}
