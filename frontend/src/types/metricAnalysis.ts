export type WindowUnit = 'TRADE_DAY' | 'WEEK' | 'MONTH' | 'QUARTER' | 'HALF_YEAR' | 'YEAR';
export type WindowBasis = 'REPORT_PERIOD' | 'CALENDAR' | 'TRADE_BAR';
export interface MetricWindow { length: number; unit: WindowUnit; basis: WindowBasis; }
export interface MetricAggregation {
    method: 'NONE' | 'AVG' | 'SUM' | 'MIN' | 'MAX' | 'GEO_AVG' | 'CGR';
    window?: MetricWindow;
    geometricMode?: 'VALUE' | 'GROWTH_FACTOR';
    rateBasis?: 'PER_PERIOD' | 'ANNUALIZED';
}
export interface MetricExpression { id: string; metricCode: string; aggregation: MetricAggregation; samplePeriod?: { unit: WindowUnit; basis: Exclude<WindowBasis, 'TRADE_BAR'> }; }
export interface TemporalCondition {
    id: string; left: MetricExpression;
    operator: 'GT' | 'GTE' | 'LT' | 'LTE' | 'EQ' | 'NE' | 'IN' | 'NOT_IN' | 'IS_NULL' | 'IS_NOT_NULL';
    right?: { kind: 'CONSTANT'; value: unknown } | { kind: 'METRIC'; expression: MetricExpression };
    observation?: { mode: 'ALL'; window: MetricWindow };
    nextOperator?: 'AND' | 'OR';
}
export interface TemporalCapabilities { units?: WindowUnit[]; bases?: WindowBasis[]; methods?: MetricAggregation['method'][]; valueBasis?: string; valueKind?: string; outputUnit?: string; growthChain?: { nonOverlapping: boolean; units: WindowUnit[]; basis: WindowBasis }; defaultUnit?: WindowUnit; defaultBasis?: WindowBasis; }
export function rawExpression(metricCode: string): MetricExpression { return { id: crypto.randomUUID(), metricCode, aggregation: { method: 'NONE' } }; }
export function newTemporalCondition(metricCode: string): TemporalCondition { return { id: crypto.randomUUID(), left: rawExpression(metricCode), operator: 'GT', right: { kind: 'CONSTANT', value: '' } }; }
export function expressionText(expression?: MetricExpression): string {
    if (!expression) return '-';
    const a = expression.aggregation;
    const w = a.window || expression.samplePeriod;
    const units = { TRADE_DAY: '交易日', WEEK: '周', MONTH: '月', QUARTER: '季度', HALF_YEAR: '半年', YEAR: '年' };
    return `${expression.metricCode} · ${a.method}${w ? ` ${'length' in w ? w.length : ''}${units[w.unit]}` : ''}${a.rateBasis === 'ANNUALIZED' ? '（年化）' : a.rateBasis === 'PER_PERIOD' ? '（每期）' : ''}${a.geometricMode ? ` ${a.geometricMode}` : ''}`;
}
export function conditionText(condition?: TemporalCondition): string {
    if (!condition?.left) return '-';
    const right = condition.right?.kind === 'METRIC' ? expressionText(condition.right.expression) : String(condition.right?.value ?? '');
    const w = condition.observation?.window;
    return `${expressionText(condition.left)} ${condition.operator} ${right}${w ? `；连续${w.length}${w.unit}全部满足` : ''}`;
}

export function allowedBases(unit: WindowUnit, bases: WindowBasis[], observation = false): WindowBasis[] {
    return bases.filter(b => b === 'REPORT_PERIOD' ? ['QUARTER','HALF_YEAR','YEAR'].includes(unit) : b === 'TRADE_BAR' ? unit === 'TRADE_DAY' && !observation : true);
}
export function outputUnit(expression: MetricExpression, baseUnit?: string): string | undefined {
    return expression.aggregation.method === 'CGR' || expression.aggregation.geometricMode === 'GROWTH_FACTOR' ? 'RATIO' : baseUnit;
}

export function cloneCondition(condition: TemporalCondition): TemporalCondition {
    const cloned = JSON.parse(JSON.stringify(condition)) as TemporalCondition;
    cloned.id = crypto.randomUUID(); cloned.left.id = crypto.randomUUID();
    if (cloned.right?.kind === 'METRIC') cloned.right.expression.id = crypto.randomUUID();
    return cloned;
}
