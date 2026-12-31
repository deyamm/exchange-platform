import type { RuntimeKind } from '/@/types/strategyRuntime';

/** 列表、详情与保存记录的展示用语；协议编码和版本快照保持原值。 */
export const runtimeKinds: Record<RuntimeKind, string> = {
  instances: '运行实例',
  events: '运行事件',
  runs: '执行尝试',
  decisions: '策略决策',
};

const statuses: Record<string, string> = {
  STOPPED: '已停止',
  PENDING: '待执行',
  RUNNING: '运行中',
  SUCCEEDED: '计算成功',
  FAILED: '失败',
  CANCELLED: '已取消',
  EXPIRED: '执行超时',
  VALID: '有效配置',
  HOLD: '维持配置',
  NO_DECISION: '无有效决策',
  AVAILABLE: '可用',
  UNKNOWN: '未知',
  STALE: '已失效',
  NOT_PROVIDED: '未提供',
  NOT_AVAILABLE: '不可用',
};
export function statusLabel(value: string): string {
  return statuses[value] || value;
}
export function statusType(value: string): 'success' | 'warning' | 'danger' | 'info' {
  if (['VALID', 'SUCCEEDED', 'AVAILABLE'].includes(value)) return 'success';
  if (['FAILED', 'STALE'].includes(value)) return 'danger';
  if (['PENDING', 'RUNNING', 'EXPIRED', 'NO_DECISION'].includes(value)) return 'warning';
  return 'info';
}
export function environmentLabel(value: string): string {
  return (
    (
      {
        INDEPENDENT_PORTFOLIO: '独立组合',
        DAILY_ACCOUNT: '日常模拟账户',
        HISTORICAL_BACKTEST: '历史回测',
        THEORETICAL: '组合理论表现',
        SIMULATED_DAILY: '模拟账户实际表现',
        SIMULATED_HISTORICAL: '历史回测表现',
        P: '独立组合',
        H: '模拟账户',
        B: '历史回测',
      } as Record<string, string>
    )[value] || value
  );
}
export function eventLabel(value: string): string {
  return (
    ({ DECISION: '投资决策', EXIT_RISK: '退出检查' } as Record<string, string>)[value] || value
  );
}
export function feedbackLabel(value: string): string {
  return (
    (
      {
        ADOPTED: '已采用',
        REJECTED: '未采用',
        NO_ACTION: '无需调整',
        EFFECTIVE: '已生效',
        REPLACED: '已替换',
        APPLIED: '已应用',
        COMPLETED: '已完成',
        SUCCEEDED: '执行成功',
        FAILED: '执行失败',
      } as Record<string, string>
    )[value] || statusLabel(value)
  );
}
export function availabilityLabel(value: string): string {
  return ({ RETAINED: '已保存', NOT_RETAINED: '未保存' } as Record<string, string>)[value] || value;
}
/** 兼容历史保存的说明，不改写审计依据和版本内容。 */
export function runtimeText(value = ''): string {
  const replacements: Record<string, string> = {
    当前保存投影: '当前持仓快照',
    原决策: '策略决策',
    原目标: '决策目标',
    原记录: '历史记录',
    原件: '保存记录',
    原ID: '记录编号',
    绝对权重: '总资产占比',
    投资净现金: '净投入资金',
  };
  return value.replace(
    /当前保存投影|原决策|原目标|原记录|原件|原ID|绝对权重|投资净现金/g,
    (word) => replacements[word],
  );
}
