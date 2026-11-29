import type { LogicOperator, MetricCondition, MetricConditionGroup } from '/@/types/screening';

export interface LinkedMetricCondition extends MetricCondition {
    nextOperator: LogicOperator;
}

const MAX_GROUPS = 256;
const MAX_CONDITIONS = 4096;

/**
 * 组内 AND 优先于 OR。转换为现有后端支持的两层表达式，不在浏览器计算指标值。
 * 组间 OR 时直接合并各组的 AND 分支；组间 AND 时将各组转换为合取范式。
 */
export function serializeConditionGroups(
    groups: LinkedMetricCondition[][],
    groupOperator: LogicOperator,
): MetricConditionGroup[] {
    if (!groups.length || groups.some((group) => !group.length)) {
        throw new Error('每个条件组至少需要一个指标条件');
    }

    const result: MetricConditionGroup[] = [];
    let conditionCount = 0;
    for (const group of groups) {
        const andRuns: MetricCondition[][] = [[]];
        group.forEach(({ nextOperator, ...condition }, index) => {
            andRuns[andRuns.length - 1].push(condition);
            if (index < group.length - 1 && nextOperator === 'OR') andRuns.push([]);
        });

        let converted: MetricConditionGroup[];
        if (groupOperator === 'OR' || andRuns.length === 1) {
            converted = andRuns.map((conditions) => ({ operator: 'AND', conditions }));
        } else {
            // (A AND B) OR C = (A OR C) AND (B OR C)。
            let clauses: MetricCondition[][] = [[]];
            for (const run of andRuns) {
                if (clauses.length * run.length > MAX_GROUPS) throw complexityError();
                clauses = clauses.flatMap((clause) => run.map((condition) => [...clause, condition]));
                if (clauses.length * clauses[0].length > MAX_CONDITIONS) throw complexityError();
            }
            converted = clauses.map((conditions) => ({ operator: 'OR', conditions }));
        }

        conditionCount += converted.reduce((count, item) => count + item.conditions.length, 0);
        if (result.length + converted.length > MAX_GROUPS || conditionCount > MAX_CONDITIONS) {
            throw complexityError();
        }
        result.push(...converted);
    }
    return result;
}

function complexityError() {
    return new Error('条件组合过于复杂，请减少组内 AND/OR 混用或拆分筛选（最多 256 个转换组、4096 个条件项）');
}
