export interface AlertMessage {
	id: number;
	ruleId?: number;
	targetType: 'STOCK' | 'INDEX' | string;
	targetCode: string;
	targetNameSnapshot?: string;
	metricCode: string;
	metricNameSnapshot?: string;
	unitSnapshot?: string;
	operator: string;
	/** 服务端生成的幂等标识，区分绑定、配置版本及本次输入。 */
	evaluationKey: string;
	/** 触发时的条件快照与分析证据，展示时不重新计算。 */
	evidenceJson: string;
	messageTitle: string;
	messageContent: string;
	dataTime?: string;
	triggeredAt?: string;
	readStatus?: string;
	processStatus?: string;
}
