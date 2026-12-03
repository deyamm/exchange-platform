/** 标签页面的业务类型；定义、标的汇总和单项来源分别建模。 */
import type { TargetRef, TargetType } from './targetScope';
import type { CommonStatus } from './appscene/constants';

/** 共享标签公共定义，已有来源或关联后适用类型不能改变。 */
export interface TagDefinition {
    tagCode: string;
    tagName: string;
    targetType: TargetType;
    category?: string;
    color: string;
    description?: string;
    status: CommonStatus;
    ruleCount?: number;
    activeTargetCount?: number;
    pendingTargetCount?: number;
}
/** 标签及标的汇总分页条件，来源类型与当前有效状态分别筛选。 */
export interface TagQuery {
    keyword?: string;
    targetType?: TargetType | '';
    targetCode?: string;
    category?: string;
    status?: CommonStatus | '';
    sourceType?: 'RULE' | 'MANUAL' | 'BOTH' | '';
    state?: 'ACTIVE' | 'PENDING' | 'INACTIVE' | '';
    pageNo?: number;
    pageSize?: number;
}
/** 按标签和完整标的身份合并后的结果，多个有效来源只产生一条记录。 */
export interface TaggedTarget extends TargetRef {
    tagCode: string;
    tagName: string;
    state: string;
    sourceTypes?: ('RULE' | 'MANUAL')[];
    activeSourceCount: number;
    pendingSourceCount: number;
}
/** 单个手工或规则来源，保留当前状态、最近确定结论和业务审计信息。 */
export interface TagSource {
    id?: number;
    sourceType: 'MANUAL' | 'RULE';
    state: string;
    reason?: string;
    ruleCode?: string;
    ruleName?: string;
    configVersion?: number;
    lastTruth?: string;
    lastKnownTruth?: string;
    lastKnownAt?: string;
    featureDescription?: string;
    judgementBasis?: string;
    reviewAt?: string;
    createdBy?: string;
    updatedBy?: string;
    createdAt?: string;
    updatedAt?: string;
    evaluatedAt?: string;
    windowStart?: string;
    windowEnd?: string;
}
export const TAG_STATE_TEXT: Record<string, string> = { ACTIVE: '有效', PENDING: '待确认', INACTIVE: '失效' };
