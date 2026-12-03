import http from '/@/utils/http';
import type { AlertRuleQueryParams, AlertRuleSaveRequest } from '/@/types/alertrule/constants';
import type { AlertRule, AlertRuleTarget } from '/@/types/alertrule/entity';
import type { CommonStatus } from '/@/types/appscene/constants';
import type { PageResult } from '/@/types/common';
import type { TargetRef, TargetType } from '/@/types/targetScope';

const base = '/api/v1/analytics/alert-rules';
const ruleUrl = (code: string) => `${base}/${encodeURIComponent(code)}`;
export function queryAlertRulePage(params: AlertRuleQueryParams): Promise<PageResult<AlertRule>> {
    return http.get<PageResult<AlertRule>, PageResult<AlertRule>>(base, { params });
}
export function getAlertRule(code: string): Promise<AlertRule> {
    return http.get<AlertRule, AlertRule>(ruleUrl(code));
}
export function saveOrUpdateAlertRule(data: AlertRuleSaveRequest): Promise<AlertRule> {
    return http.post<AlertRule, AlertRule>(base, data);
}
export function updateAlertRuleStatus(code: string, status: CommonStatus): Promise<AlertRule> {
    return http.post<AlertRule, AlertRule>(`${ruleUrl(code)}/status`, { status });
}
export function deleteAlertRule(code: string): Promise<void> {
    return http.delete<void, void>(ruleUrl(code));
}
export function queryAlertRuleTargets(code: string, pageNo = 1, pageSize = 20): Promise<PageResult<AlertRuleTarget>> {
    return http.get<PageResult<AlertRuleTarget>, PageResult<AlertRuleTarget>>(`${ruleUrl(code)}/targets`, {
        params: { pageNo, pageSize },
    });
}
export function addAlertRuleTarget(
    code: string,
    target: Pick<TargetRef, 'targetType' | 'targetCode'>
): Promise<AlertRuleTarget> {
    return http.post<AlertRuleTarget, AlertRuleTarget>(`${ruleUrl(code)}/targets`, {
        targetType: target.targetType,
        targetCode: target.targetCode,
    });
}
export function removeAlertRuleTarget(code: string, targetType: TargetType, targetCode: string): Promise<number> {
    return http.delete<number, number>(`${ruleUrl(code)}/targets/${encodeURIComponent(targetCode)}`, {
        params: { targetType },
    });
}

/** 请求规则标签异步刷新，返回接受状态，不同步进行指标计算。 */
export function refreshRuleTags(code: string): Promise<{ accepted: boolean }> {
    return http.post(`${ruleUrl(code)}/tag-refresh`);
}
