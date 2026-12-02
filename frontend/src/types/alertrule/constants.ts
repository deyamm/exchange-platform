import type { CommonStatus } from '/@/types/appscene/constants';
import type { AssetType } from '/@/types/asset';
export type RuleType = 'PRICE' | 'METRIC' | 'ANNOUNCEMENT';
export interface AlertRuleQueryParams {
    keyword?: string;
    ruleCode?: string;
    ruleName?: string;
    targetCode?: string;
    targetType?: AssetType | '';
    metricCategory?: string;
    selectable?: boolean;
    bindingTargetCode?: string;
    ruleType?: RuleType | '';
    status?: CommonStatus | '';
    pageNo?: number;
    pageSize?: number;
}
export interface AlertRuleSaveRequest {
    ruleCode: string;
    ruleName: string;
    ruleType: 'METRIC';
    metricCode: string;
    operator: 'GT' | 'GTE' | 'LT' | 'LTE' | 'EQ' | 'NE';
    threshold: number;
    condition?: unknown;
    status: CommonStatus;
    description?: string;
}
