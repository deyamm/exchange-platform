/** 固定单位及十进制位移；输入与显示不经二进制浮点换算。 */
export const unitOptions: Record<string, { value: string; label: string }[]> = {
	NUMBER: [
		{ value: 'NUMBER', label: '数值' },
		{ value: 'MULTIPLE', label: '倍' },
	],
	PERCENT: [
		{ value: 'PERCENT', label: '百分数（20 表示 20%）' },
		{ value: 'RATIO', label: '比例（0.20 表示 20%）' },
	],
	PRICE: [
		{ value: 'CNY', label: '元' },
		{ value: 'POINT', label: '点' },
	],
	AMOUNT: [],
	QUANTITY: [],
};
const prefixes = [
	['', '', 0],
	['THOUSAND_', '千', 3],
	['TEN_THOUSAND_', '万', 4],
	['MILLION_', '百万', 6],
	['HUNDRED_MILLION_', '亿', 8],
	['BILLION_', '十亿', 9],
] as const;
const unitDefinitions: Record<string, { label: string; exponent: number }> = {
	NUMBER: { label: '', exponent: 0 },
	MULTIPLE: { label: '倍', exponent: 0 },
	CNY: { label: '元', exponent: 0 },
	POINT: { label: '点', exponent: 0 },
	RATIO: { label: '%', exponent: -2 },
	PERCENT: { label: '%', exponent: -2 },
};
for (const [prefix, label, exponent] of prefixes) {
	unitOptions.AMOUNT.push({ value: prefix + 'CNY', label: label + '元' });
	unitDefinitions[prefix + 'CNY'] = { label: label + '元', exponent };
	for (const [code, name] of [
		['SHARE', '股'],
		['ITEM', '个'],
		['UNIT', '份'],
	]) {
		unitOptions.QUANTITY.push({ value: prefix + code, label: label + name });
		unitDefinitions[prefix + code] = { label: label + name, exponent };
	}
}
/** 以字符串移动十进制小数点，避免大金额与精细比例丢失精度。 */
export function shiftDecimal(value: unknown, exponent: number): string {
	const text = String(value ?? '');
	const match = /^([+-]?)(\d*)(?:\.(\d*))?(?:[eE]([+-]?\d+))?$/.exec(text);
	if (!match || (!match[2] && !match[3])) return text;
	const digits = (match[2] || '') + (match[3] || '');
	const point = (match[2] || '').length + Number(match[4] || 0) + exponent;
	if (Math.abs(point) > 10000) return text;
	const padded =
		point <= 0
			? '0.' + '0'.repeat(-point) + digits
			: point >= digits.length
			? digits + '0'.repeat(point - digits.length)
			: digits.slice(0, point) + '.' + digits.slice(point);
	const [whole, fraction = ''] = padded.split('.');
	const clean = (whole.replace(/^0+(?=\d)/, '') || '0') + (fraction.replace(/0+$/, '') ? '.' + fraction.replace(/0+$/, '') : '');
	return (match[1] === '-' && clean !== '0' ? '-' : '') + clean;
}
/** 将固定的十进制倍率转换为小数点位移。 */
export function scaleExponent(scale = '1'): number {
	const match = /^0\.(0*)1$/.exec(scale);
	return match ? -(match[1].length + 1) : /^10*$/.test(scale) ? scale.length - 1 : 0;
}
/** 把规范单位的计算结果还原为本次执行的显示单位。 */
export function formatMetricValue(value: unknown, unit?: string, detail?: Record<string, any>): string {
	if (value === null || value === undefined || value === '') return '—';
	if (typeof value === 'boolean') return value ? '是' : '否';
	const definition = unitDefinitions[unit || ''];
	const label = detail?.displayUnit ?? definition?.label ?? unit ?? '';
	const exponent = detail?.displayScale ? scaleExponent(detail.displayScale) : definition?.exponent || 0;
	return shiftDecimal(value, -exponent) + (label ? ` ${label}` : '');
}
