/** 筛选、排行、对比与提醒共用的 V2 时间表达式及条件定义。 */
export type WindowUnit = 'DAY' | 'TRADE_DAY' | 'WEEK' | 'MONTH' | 'QUARTER' | 'HALF_YEAR' | 'YEAR';
export type WindowBasis = 'REPORT_PERIOD' | 'CALENDAR' | 'TRADE_BAR';

/** 长度与周期依据共同确定窗口；有效日线与连续交易日的缺失语义不同。 */
export interface MetricWindow {
	length: number;
	unit: WindowUnit;
	basis: WindowBasis;
}
/** 非 NONE 方法需要窗口；几何均值与 CGR 还需显式声明计算口径。 */
export interface MetricAggregation {
	method: 'NONE' | 'AVG' | 'SUM' | 'MIN' | 'MAX' | 'GEO_AVG' | 'CGR';
	window?: MetricWindow;
	geometricMode?: 'VALUE' | 'GROWTH_FACTOR';
	rateBasis?: 'PER_PERIOD' | 'ANNUALIZED';
}
/** 财务报告位置与取值口径；所有财务指标均可选择当季值。 */
export interface FinancialSelection {
	reportType: 'Q1' | 'H1' | 'Q3' | 'ANNUAL';
	valueMode: 'REPORTED' | 'QUARTER';
}
/** id 标识表达式实例，同一基础指标可以对应多个窗口与聚合定义。 */
export interface MetricExpression {
	id: string;
	metricCode: string;
	aggregation: MetricAggregation;
	financial?: FinancialSelection;
	displayLength?: number;
	samplePeriod?: { unit: WindowUnit; basis: Exclude<WindowBasis, 'TRADE_BAR'> };
}
/** 右侧支持常量或指标表达式；ALL 观察要求整个窗口逐期满足。 */
export interface TemporalCondition {
	id: string;
	left: MetricExpression;
	operator: 'GT' | 'GTE' | 'LT' | 'LTE' | 'EQ' | 'NE' | 'IN' | 'NOT_IN' | 'IS_NULL' | 'IS_NOT_NULL';
	right?: { kind: 'CONSTANT'; value: unknown } | { kind: 'METRIC'; expression: MetricExpression };
	observation?: { mode: 'ALL'; window: MetricWindow };
	nextOperator?: 'AND' | 'OR';
}
/** 服务端公开的时间能力，仅用于约束编辑选项，不包含物理表列定位。 */
export interface TemporalCapabilities {
	metricName?: string;
	financial?: boolean;
	reportTypes?: ('Q1' | 'H1' | 'Q3' | 'ANNUAL')[];
	inputScale?: string;
	displayUnit?: string;
	displayScale?: string;
	dataType?: 'NUMBER' | 'DATE' | 'DATETIME' | 'TEXT' | 'BOOLEAN';
	semanticType?: 'NUMBER' | 'PERCENT' | 'PRICE' | 'AMOUNT' | 'QUANTITY';
	methods?: MetricAggregation['method'][];
	geometricModes?: ('VALUE' | 'GROWTH_FACTOR')[];
	periods?: { unit: WindowUnit; bases: WindowBasis[] }[];
	defaultPeriod?: { unit: WindowUnit; basis: WindowBasis };
	outputUnit?: string;
}
/** 从同一周期选项读取合法依据，避免单位和依据产生非法组合。 */
export function capabilityBases(capabilities: TemporalCapabilities, unit: WindowUnit, observation = false): WindowBasis[] {
	return (capabilities.periods?.find((period) => period.unit === unit)?.bases || []).filter((basis) => !observation || basis !== 'TRADE_BAR');
}
/** 创建独立原值表达式；未设置采样周期时使用最新可见原值。 */
export function rawExpression(metricCode: string): MetricExpression {
	return { id: crypto.randomUUID(), metricCode, aggregation: { method: 'NONE' } };
}
/** 初始化可编辑条件，常量保留字符串形式以避免十进制精度损失。 */
export function newTemporalCondition(metricCode: string): TemporalCondition {
	return { id: crypto.randomUUID(), left: rawExpression(metricCode), operator: 'GT', right: { kind: 'CONSTANT', value: '' } };
}
/** 将聚合、窗口与增长口径汇总为结果及历史记录使用的说明。 */
export const reportLabels = { Q1: '一季报', H1: '半年报', Q3: '三季报', ANNUAL: '年报' };
export const periodLabels: Record<WindowUnit, string> = {
	DAY: '日',
	TRADE_DAY: '交易日',
	WEEK: '周',
	MONTH: '月',
	QUARTER: '季度',
	HALF_YEAR: '半年',
	YEAR: '年',
};
export function expressionText(expression?: MetricExpression): string {
	if (!expression) return '-';
	const a = expression.aggregation;
	const w = a.window || expression.samplePeriod;
	const units = { DAY: '日', TRADE_DAY: '交易日', WEEK: '周', MONTH: '月', QUARTER: '季度', HALF_YEAR: '半年', YEAR: '年' };
	return `${expression.metricCode}${
		expression.financial
			? `｜${reportLabels[expression.financial.reportType]}｜${expression.financial.valueMode === 'QUARTER' ? '当季值' : '报告值'}`
			: ''
	} · ${
		{
			NONE: '直接取值',
			AVG: '平均',
			SUM: '合计',
			MIN: '最小',
			MAX: '最大',
			GEO_AVG: '几何均值',
			CGR: expression.financial ? '年均复合增长' : '复合增长',
		}[a.method]
	}${w ? ` ${'length' in w ? w.length : ''}${units[w.unit]}` : ''}${
		a.rateBasis === 'ANNUALIZED' ? '（年化）' : a.rateBasis === 'PER_PERIOD' ? '（每期）' : ''
	}${a.geometricMode ? ` ${{ VALUE: '正值', GROWTH_FACTOR: '增长因子' }[a.geometricMode]}` : ''}`;
}
/** 在表达式说明上补充比较操作数与连续观察范围。 */
export function conditionText(condition?: TemporalCondition): string {
	if (!condition?.left) return '-';
	const right = condition.right?.kind === 'METRIC' ? expressionText(condition.right.expression) : String(condition.right?.value ?? '');
	const w = condition.observation?.window;
	return `${expressionText(condition.left)} ${
		{
			GT: '大于',
			GTE: '大于等于',
			LT: '小于',
			LTE: '小于等于',
			EQ: '等于',
			NE: '不等于',
			IN: '属于',
			NOT_IN: '不属于',
			IS_NULL: '为空',
			IS_NOT_NULL: '非空',
		}[condition.operator]
	} ${right}${w ? `；最近${w.length}${periodLabels[w.unit]}全部满足` : ''}`;
}

/** 增长类计算返回比率，其余表达式沿用基础指标单位。 */
export function outputUnit(expression: MetricExpression, baseUnit?: string): string | undefined {
	return expression.aggregation.method === 'CGR' || expression.aggregation.geometricMode === 'GROWTH_FACTOR' ? 'RATIO' : baseUnit;
}

/** 深拷贝条件并重建两侧表达式 ID，避免复制后与原条件发生身份冲突。 */
export function cloneCondition(condition: TemporalCondition): TemporalCondition {
	const cloned = JSON.parse(JSON.stringify(condition)) as TemporalCondition;
	cloned.id = crypto.randomUUID();
	cloned.left.id = crypto.randomUUID();
	if (cloned.right?.kind === 'METRIC') cloned.right.expression.id = crypto.randomUUID();
	return cloned;
}
