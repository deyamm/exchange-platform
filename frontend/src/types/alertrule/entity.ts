import type { RuleType } from './constants';
import type { CommonStatus } from '/@/types/appscene/constants';
import type { AssetType } from '/@/types/asset';

export interface AlertRule {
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

export function createDefaultAlertRule(): AlertRule {
	return {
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
