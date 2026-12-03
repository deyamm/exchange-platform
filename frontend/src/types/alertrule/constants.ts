import type { CommonStatus } from '/@/types/appscene/constants';
import type { AssetType } from '/@/types/asset';
export type RuleType = 'PRICE' | 'METRIC' | 'ANNOUNCEMENT';
export interface AlertRuleQueryParams {
    outputMode?: '' | 'NOTICE' | 'TAG' | 'BOTH';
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
/** 完整规则保存协议；输出字段省略时保留既有配置，空标签列表表示主动撤销。 */
export interface AlertRuleSaveRequest {
    notificationEnabled?: boolean;
    tagCodes?: string[];
    expectedConfigVersion?: number;
    ruleCode: string;
    ruleName: string;
    ruleType: 'METRIC';
    metricCode: string;
    /** 提交完整共享 V2 条件，包含两侧表达式及可选连续观察窗口。 */
    condition: import('/@/types/metricAnalysis').TemporalCondition;
    status: CommonStatus;
    description?: string;
}
