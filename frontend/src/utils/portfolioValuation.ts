/** 展示专用十进制格式化；BigInt保持原18位比例，展示值不回写计算。 */
function scaled(value: string): bigint {
  const match = /^(-?)(\d+)(?:\.(\d{1,18}))?$/.exec(value);
  if (!match) throw new Error('净值数值格式无效');
  return (match[1] ? -1n : 1n) * BigInt(match[2] + (match[3] || '').padEnd(18, '0'));
}

/** 比例转百分数，偏离为百分点；仅展示截断至小数点后6位。 */
export function valuationPercent(value: string, baseline = '0'): string {
  const difference = scaled(value) - scaled(baseline);
  const display = difference / 10_000_000_000n;
  const absolute = display < 0n ? -display : display;
  return `${display < 0n ? '-' : ''}${absolute / 1_000_000n}.${String(
    absolute % 1_000_000n,
  ).padStart(6, '0')}`;
}
