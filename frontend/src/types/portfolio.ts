/** 可识别的组合分类；当前编辑器仅开放 RESEARCH。 */
export type PortfolioCategory = 'RESEARCH' | 'STRATEGY_MODEL' | 'SIMULATED_INVESTMENT';

/** 主档启停状态，停用不等于删除。 */
export type PortfolioStatus = 'ENABLED' | 'DISABLED';

/** 主档读模型，尚未产生的关联和配置版本保持 null。 */
export interface Portfolio {
	id: number;
	portfolioCode: string;
	portfolioName: string;
	description: string | null;
	category: PortfolioCategory;
	investmentObjective: string | null;
	benchmark: { targetType: 'INDEX'; targetCode: string; targetName: string } | null;
	status: PortfolioStatus;
	/** 主档并发控制号，与资产配置版本相互独立。 */
	revision: number;
	strategyId: number | null;
	accountId: number | null;
	currentConfigVersion: number | null;
	capabilityDescription: string;
	createdAt: string;
	updatedAt: string;
}

/** 主档全量保存请求，更新时携带原 revision。 */
export interface PortfolioSaveRequest {
	portfolioCode: string;
	portfolioName: string;
	description: string;
	category: PortfolioCategory;
	investmentObjective: string;
	benchmarkCode: string | null;
	revision?: number;
}

/** 列表查询条件，空分类和状态表示不筛选。 */
export interface PortfolioQuery {
	keyword: string;
	category: PortfolioCategory | '';
	status: PortfolioStatus | '';
	pageNo: number;
	pageSize: number;
}

/** 分类展示与能力提示，不以存在枚举项表示该模式已经可用。 */
export const PORTFOLIO_CATEGORIES = [
	{ value: 'RESEARCH', label: '研究组合' },
	{ value: 'STRATEGY_MODEL', label: '策略模型组合', disabled: true },
	{ value: 'SIMULATED_INVESTMENT', label: '模拟投资组合', disabled: true },
] as const;

/** 将分类编码转换为展示名称，未知值保留原始编码。 */
export function portfolioCategoryLabel(value: PortfolioCategory) {
	return PORTFOLIO_CATEGORIES.find((item) => item.value === value)?.label || value;
}
