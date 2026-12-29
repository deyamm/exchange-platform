/** 投资页面展示规则；保留输入十进制文本，舍入结果绝不参与保存或计算。 */
type DecimalInput = string | number | null | undefined;

function decimal(value: DecimalInput): { units: bigint; scale: number } | null {
  if (value == null) return null;
  const match = /^([+-]?)(\d+)(?:\.(\d*))?(?:[eE]([+-]?\d+))?$/.exec(String(value));
  if (!match) return null;
  const exponent = Number(match[4] || 0);
  if (!Number.isInteger(exponent) || Math.abs(exponent) > 100) return null;
  const fraction = match[3] || '';
  const scale = fraction.length - exponent;
  const units = BigInt(match[2] + fraction) * (match[1] === '-' ? -1n : 1n);
  return scale < 0 ? { units: units * 10n ** BigInt(-scale), scale: 0 } : { units, scale };
}

/** 四舍五入（负数按绝对值舍入），并消除展示上的负零。 */
function display(units: bigint, scale: number, digits: number): string {
  const absolute = units < 0n ? -units : units;
  const divisor = 10n ** BigInt(Math.max(0, scale - digits));
  const rounded =
    scale > digits ? (absolute + divisor / 2n) / divisor : absolute * 10n ** BigInt(digits - scale);
  const text = rounded.toString().padStart(digits + 1, '0');
  return `${units < 0n && rounded !== 0n ? '-' : ''}${
    digits ? `${text.slice(0, -digits)}.${text.slice(-digits)}` : text
  }`;
}

export function formatDecimal(value: DecimalInput, digits = 4): string {
  const parsed = decimal(value);
  return parsed ? display(parsed.units, parsed.scale, digits) : '—';
}

export const formatMoney = (value: DecimalInput): string => formatDecimal(value, 2);
export const formatPrice = (value: DecimalInput): string => formatDecimal(value, 4);
export const formatNav = (value: DecimalInput): string => formatDecimal(value, 4);

/** 输入已经是百分数（如草稿50），不再乘100。 */
export const formatPercent = (value: DecimalInput): string => formatDecimal(value, 2);

/** 归一比例转百分数；差值先精确相减，再舍入为两位百分点。 */
export function ratioNumber(value: DecimalInput, baseline: DecimalInput = '0'): string {
  const left = decimal(value);
  const right = decimal(baseline);
  if (!left || !right) return '—';
  const scale = Math.max(left.scale, right.scale);
  const units =
    left.units * 10n ** BigInt(scale - left.scale) -
    right.units * 10n ** BigInt(scale - right.scale);
  return display(units * 100n, scale, 2);
}

export function formatRatio(value: DecimalInput): string {
  const formatted = ratioNumber(value);
  return formatted === '—' ? formatted : `${formatted}%`;
}

/** 数量不另行压缩精度，仅去除十进制文本中的尾零。 */
export function formatQuantity(value: DecimalInput): string {
  const parsed = decimal(value);
  if (!parsed) return '—';
  const text = display(parsed.units, parsed.scale, parsed.scale);
  return text.includes('.') ? text.replace(/\.?0+$/, '') : text;
}
