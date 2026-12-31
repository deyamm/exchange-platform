/** 展示名称与接口枚举分开，历史记录仍按保存的标识读取。 */
export const statusLabels: Record<string, string> = {
  CONFIGURED: '待执行',
  QUEUED: '排队中',
  RUNNING: '执行中',
  CANCEL_REQUESTED: '取消中',
  TERMINATING: '收尾中',
  SUCCEEDED: '已完成',
  FAILED: '执行失败',
  CANCELLED: '已取消',
  ACCEPTED: '已受理',
  STARTED: '已开始',
  COMPLETED: '已完成',
};
export const statusText = (status: string) => statusLabels[status] || status || '—';
export function statusType(status: string): 'success' | 'danger' | 'warning' | 'info' {
  if (status === 'SUCCEEDED') return 'success';
  if (status === 'FAILED') return 'danger';
  if (['QUEUED', 'RUNNING', 'CANCEL_REQUESTED', 'TERMINATING'].includes(status)) return 'warning';
  return 'info';
}
export const metricLabels: Record<string, string> = {
  cumulativeReturn: '累计收益',
  intervalReturn: '区间收益',
  annualizedReturn: '年化收益',
  maxDrawdown: '最大回撤',
  annualizedVolatility: '年化波动率',
  sharpe: '夏普比率',
};
const phaseLabels: Record<string, string> = {
  ACCEPTED: '已受理',
  CALENDAR: '日历校验',
  INITIALIZE: '账户初始化',
  OPEN: '盘前处理',
  CLOSE_CLOCK: '收盘处理',
  SNAPSHOT: '日终估值',
  RETURNS: '收益计算',
  ADOPT_DECISION: '应用投资决策',
  ADOPT_EXIT_RISK: '应用风控决策',
  INITIAL: '初始化',
  PRETRADE: '盘前准备',
  DECISION: '投资决策',
  EXIT_RISK: '退出与风控',
  REBALANCE: '调仓',
  CLOSE: '日终处理',
  COMPLETED: '已完成',
};
export const phaseText = (phase: string) => phaseLabels[phase] || phase || '—';

/** HTTP 适配器可能抛出 Error 或带 message 的业务响应。 */
export function requestMessage(failure: unknown): string {
  if (
    failure &&
    typeof failure === 'object' &&
    'message' in failure &&
    typeof failure.message === 'string'
  )
    return failure.message;
  return '请求失败，请稍后重试';
}
