import type { AccountReturnResult } from '/@/types/account';

/** 只解析保存结果；损坏或未知版本不能作为零收益展示。 */
export function readReturnResult(text: string | null | undefined): AccountReturnResult | null {
  try {
    const value = JSON.parse(text || 'null');
    if (
      value?.schemaVersion !== 1 ||
      value.calculationVersion !== 'h-returns-v1' ||
      !Array.isArray(value.points) ||
      !value.summary ||
      !value.benchmark ||
      !Array.isArray(value.benchmark.points) ||
      !Array.isArray(value.benchmark.commonDates)
    )
      return null;
    return value;
  } catch {
    return null;
  }
}

export function pnlClass(value: string | null | undefined) {
  if (!value || !/[1-9]/.test(value)) return '';
  return value.startsWith('-') ? 'loss' : 'gain';
}
