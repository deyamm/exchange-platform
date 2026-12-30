import type { StrategyTemplateBuiltin, StrategyTemplateView } from '/@/types/strategyTemplate';

/** 模板以编码和版本定位；展示与实现页共用同一套阶段、来源名称。 */
export function templateIdentity(item: StrategyTemplateBuiltin): string {
  return `${item.templateCode}@${item.version}`;
}

/** 完整模板没有所属阶段。 */
export function templateKind(item: StrategyTemplateView): string {
  return item.kind === 'COMPLETE' ? '完整模板' : '阶段模板';
}
