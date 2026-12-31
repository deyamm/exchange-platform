import type { StrategyBuiltin, StrategyImplementationView } from '/@/types/strategyImplementation';
import type { StrategyTemplateBuiltin, StrategyTemplateView } from '/@/types/strategyTemplate';

/** 列表与详情共用展示名称；原始编码仍用于请求和版本定位。 */
export const implementationSources: Record<string, string> = {
  BUILTIN: '系统内置',
  UPLOAD: '文件上传',
  DEVELOPMENT: '开发端注册',
};

export const implementationStages: Record<string, string> = {
  SELECTION: '标的选择',
  TIMING: '择时',
  POSITION: '仓位管理',
  EXIT_RISK: '退出风控',
};

/** 编码和版本共同定位实现，避免同名或多版本混淆。 */
export function identityKey(item: StrategyBuiltin): string {
  return `${item.implementationCode}@${item.version}`;
}

/** 完整型实现不拆分为阶段。 */
export function kindLabel(item: StrategyImplementationView): string {
  return item.kind === 'COMPLETE'
    ? '完整型'
    : `阶段型 / ${implementationStages[item.stage || ''] || item.stage || '未指定'}`;
}

/** 未知状态保留原值，避免将未识别状态误报为通过。 */
export function statusLabel(status?: string): string {
  const labels: Record<string, string> = {
    PASSED: '通过',
    FAILED: '失败',
    NOT_CHECKED: '未检查',
    PRESENT: '文件完整',
    CLEANED: '已清理，历史保留',
    MISSING: '缺失',
    DIGEST_MISMATCH: '内容不符',
    SATISFIED: '版本满足',
    INCOMPATIBLE: '不兼容',
  };
  return status ? labels[status] || status : '未检查';
}

/** 仅转换已知展示值，完整声明中仍可查看原始协议编码。 */
export function declarationLabel(value: string): string {
  const labels: Record<string, string> = {
    INDEPENDENT_PORTFOLIO: '独立组合',
    DAILY_ACCOUNT: '日常账户',
    HISTORICAL_BACKTEST: '历史回测',
    DECISION: '投资决策',
    EXIT_RISK: '退出风控',
    STOCK: '股票',
    INDEX: '指数',
    CASH: '现金',
    STRING: '文本',
    INTEGER: '整数',
    DECIMAL: '小数',
    BOOLEAN: '布尔值',
    ENUM: '枚举',
    LIST: '列表',
    OBJECT: '对象',
    REJECT: '拒绝提交',
    DEFAULT: '使用默认值',
    OMIT: '不传此项',
  };
  return labels[value] || value;
}

/** 页面保留接口错误，便于失败后重试。 */
export function failureMessage(failure: unknown): string {
  if (failure instanceof Error) return failure.message;
  if (typeof failure === 'object' && failure !== null && 'message' in failure) {
    return String(failure.message);
  }
  return '请求失败，请重试';
}
/** 模板以编码和版本定位；展示与实现页共用同一套阶段、来源名称。 */
export function templateIdentity(item: StrategyTemplateBuiltin): string {
  return `${item.templateCode}@${item.version}`;
}

/** 完整模板没有所属阶段。 */
export function templateKind(item: StrategyTemplateView): string {
  return item.kind === 'COMPLETE' ? '完整模板' : '阶段模板';
}
