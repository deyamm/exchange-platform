import { queryPublishedMasterData } from '/@/api/masterdata/masterDataApi';
import { queryAppMetricPage } from '/@/api/appmetric/appMetricApi';
import { queryTargetGroupPage } from '/@/api/watchtarget/watchTargetApi';
import type { AppMetric } from '/@/types/appmetric/entity';
import type { MetricCategoryFilter } from '/@/types/appmetric/constants';
import type { PageResult } from '/@/types/common';
import type { TargetGroup } from '/@/types/watchtarget/entity';
import type { TargetScopeOption, TargetRef, TargetType } from '/@/types/targetScope';

/** MetricSelector 可见的最小指标信息，刻意不暴露 Dataset 或物理来源字段。 */
export interface SelectableMetric {
    metricCode: string;
    metricName: string;
    metricCategory: string;
    targetType?: TargetType;
    valueType?: string;
    /** 单位来自 AppMetric，只作只读展示，筛选页面绝不允许用户改写或换算。 */
    unit?: string;
}

export interface SelectableMetricQuery {
    targetType?: TargetType;
    metricCategory?: MetricCategoryFilter;
    keyword?: string;
    allowedValueTypes?: string[];
    pageNo?: number;
    pageSize?: number;
}

/**
 * 复用 AppMetric 的分页能力，并在公共边界剥离数据来源信息。
 * valueType 是当前 Dataset 字段类型的展示快照，现有指标接口尚未将其作为独立查询条件；
 * 因此在当前页结果上作兼容过滤。
 */
export async function querySelectableMetrics(query: SelectableMetricQuery): Promise<PageResult<SelectableMetric>> {
    const page = await queryAppMetricPage({
        targetType: query.targetType,
        metricCategory: query.metricCategory && query.metricCategory !== 'ALL' ? query.metricCategory : '',
        keyword: query.keyword,
        status: 'ENABLED',
        pageNo: query.pageNo || 1,
        pageSize: query.pageSize || 200,
    });
    const allowedValueTypes = new Set(query.allowedValueTypes || []);
    const records = ((page.records || []) as AppMetric[])
        .filter((metric) => !allowedValueTypes.size || Boolean(metric.fieldType)
            && allowedValueTypes.has(metric.fieldType as string))
        .map((metric) => ({
            metricCode: metric.metricCode,
            metricName: metric.metricName,
            metricCategory: metric.metricCategory,
            targetType: metric.targetType,
            valueType: metric.fieldType,
            unit: metric.unit,
        }));
    return { ...page, records };
}

/** 选择范围时仅加载启用的关注分组。 */
export async function queryEnabledTargetScopeGroups(): Promise<TargetScopeOption[]> {
    const page = await queryTargetGroupPage({ status: 'ENABLED', pageNo: 1, pageSize: 200 });
    return ((page.records || []) as TargetGroup[]).map((group) => ({
        code: group.groupCode,
        name: group.groupName,
    }));
}

/** 标的选择器复用已发布主数据查询，向业务页面只返回统一的标的字段。 */
export async function searchMarketTargets(keyword: string, targetType: TargetType = 'STOCK', limit = 10): Promise<TargetRef[]> {
    const typeCode = targetType === 'INDEX' ? 'MARKET_ASSET_INDEX'
        : targetType === 'STOCK' ? 'MARKET_ASSET_STOCK' : undefined;
    if (!typeCode) throw new Error('当前仅支持股票和指数');
    const page = await queryPublishedMasterData({
        typeCode, keywords: keyword, keywordFields: ['assetCode', 'assetName'],
        orderBy: 'assetCode', ascending: true, pageNo: 1, pageSize: Math.min(Math.max(limit, 1), 200),
    });
    return page.records.map((row: Record<string, unknown>) => ({
        targetType, targetCode: String(row.assetCode), targetName: String(row.assetName || row.assetCode),
    }));
}
