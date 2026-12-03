import http from '/@/utils/http';
import type { MetricQueryRequest, MetricValue } from '/@/types/metricValue';

/** 后续筛选、排行、对比页面共用的唯一指标取数入口。 */
export function queryMetricValues(data: MetricQueryRequest): Promise<MetricValue[]> | any {
	return http.post<MetricValue[]>('/api/v1/analytics/metric-values/query', data);
}

/** 读取服务端声明的可用时间能力，供共享表达式编辑器筛选选项。 */
export function getMetricTemporalCapabilities(metricCode: string): Promise<import('/@/types/metricAnalysis').TemporalCapabilities> | any {
	return http.get(`/api/v1/analytics/metric-values/${encodeURIComponent(metricCode)}/capabilities`);
}
