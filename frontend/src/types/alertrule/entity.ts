import type { RuleType } from './constants';
import type { CommonStatus } from '/@/types/appscene/constants';
import type { AssetType } from '/@/types/asset';

export interface AlertRule {
    notificationEnabled?: boolean;
    configVersion?: number;
    outputTags?: { tagCode: string; tagName: string; status?: string }[];
    activeTagTargetCount?: number;
    pendingTagTargetCount?: number;
    ruleCode: string;
    ruleName: string;
    ruleType: RuleType;
    targetType?: AssetType | '';
    groupCode?: string;
    metricCode?: string;
    metricName?: string;
    metricCategory?: string;
    unit?: string;
    targetCount?: number;
    boundToTarget?: boolean;
    metricAvailable?: boolean;
    /** 服务端持久化的完整条件，列表说明和规则编辑共用此定义。 */
    condition?: import('/@/types/metricAnalysis').TemporalCondition;
    noticeChannels?: string[];
    status: CommonStatus;
    description?: string;
    createdAt?: string;
    updatedAt?: string;
}

/** 新建或重新打开编辑器时显式重置输出、条件和版本，避免沿用上次编辑数据。 */
export function createDefaultAlertRule(): AlertRule {
    return {
        notificationEnabled: true,
        configVersion: undefined,
        outputTags: [],
        activeTagTargetCount: 0,
        pendingTagTargetCount: 0,
        condition: undefined,
        ruleCode: '',
        ruleName: '',
        ruleType: 'METRIC',
        targetType: '',
        groupCode: '',
        metricCode: '',
        noticeChannels: ['IN_APP'],
        status: 'ENABLED',
        description: '',
    };
}

export interface AlertRuleTarget {
    id: number;
    targetType: AssetType;
    targetCode: string;
    targetName: string;
    createdAt?: string;
    targetCount: number;
}
