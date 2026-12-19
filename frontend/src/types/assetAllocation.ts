import type { TargetRef, TargetScopeOptions } from '/@/types/targetScope';

/** 当前资产配置使用十进制比例；字符串保留用户输入精度，服务端校验0～1。 */
export type Ratio = string | number;
export interface AllocationBand {
	target: Ratio;
	min: Ratio;
	max: Ratio;
}
export interface AllocationSource {
	kind: 'ALL' | 'MARKET' | 'MANUAL' | 'INDEX' | 'BOARD' | 'WATCH_GROUP';
	values: string[];
	publisherCode?: string | null;
	level?: number | null;
}
export interface AllocationScope {
	sources: AllocationSource[];
	excludedCodes: string[];
}
export interface AllocationMember extends TargetRef {
	sourceIndexes: number[];
}
export interface ResolvedAllocationScope {
	resolvedAt: string;
	sources: AllocationSource[];
	members: AllocationMember[];
	excludedMembers: AllocationMember[];
}
export interface AssetAllocationRequest {
	revision: number;
	assetTypes: string[];
	scope: AllocationScope;
	stock: AllocationBand;
	cash: AllocationBand;
	maxSingleWeight: Ratio;
	maxIndustryWeight: Ratio;
	minHoldings: number | string;
	maxHoldings: number | string;
	minCashWeight: Ratio;
}
export interface AssetAllocation {
	portfolioId: number;
	revision: number;
	configuration: AssetAllocationRequest;
	resolvedScope: ResolvedAllocationScope;
	updatedAt: string | null;
}
export type AllocationScopeOptions = TargetScopeOptions;

/** 新配置不采用需求示例的投资参数，必填比例和限制由用户明确填写。 */
export function emptyAssetAllocation(): AssetAllocationRequest {
	return {
		revision: 0,
		assetTypes: ['STOCK', 'CASH'],
		scope: { sources: [], excludedCodes: [] },
		stock: { target: '', min: '', max: '' },
		cash: { target: '', min: '', max: '' },
		maxSingleWeight: '',
		maxIndustryWeight: '',
		minHoldings: '',
		maxHoldings: '',
		minCashWeight: '',
	};
}
