/** 账户组合的展示名称；保留接口枚举及历史记录中的原始值。 */
export function accountStatusText(value?: string): string {
  const labels: Record<string, string> = {
    VALID: '有效',
    SUPERSEDED: '已有后续修订',
    INVALIDATED: '待复核',
    CURRENT: '有效',
    STALE: '待重算',
    AVAILABLE: '可用',
    UNAVAILABLE: '不可用',
    NOT_CONFIGURED: '未设置',
    BASIS_UNKNOWN: '计算口径不明',
    MISSING: '缺少记录',
    INCONSISTENT: '账务未核对',
    SEGMENT_ENDED: '净值段结束',
    PARTIAL: '数据不完整',
  };
  return value ? labels[value] || '状态未知' : '暂无状态';
}

/** 分类来自保存时的结果，不用当前分类补齐历史数据。 */
export function classificationText(value: string): string {
  const labels: Record<string, string> = {
    STOCK: '股票',
    CASH: '现金',
    INDEX: '指数',
    FUND: '基金',
    BOND: '债券',
    FUTURE: '期货',
    SSE: '上交所',
    SZSE: '深交所',
    BSE: '北交所',
    UNKNOWN: '未分类',
  };
  return labels[value] || value;
}

export function distributionText(value: string): string {
  const labels: Record<string, string> = {
    assetType: '资产类别',
    market: '交易所',
    industry: '行业分布',
    board: '板块分布',
  };
  return labels[value] || value;
}

/** 兼容已保存结果中的旧提示，展示时转换，不改写历史依据。 */
export function accountMessage(value?: string | null): string {
  if (!value) return '';
  const replacements: Array<[string, string]> = [
    ['H原日终', '日终记录'],
    ['H原快照', '日终记录'],
    ['H原收益', '账户收益'],
    ['H原资金', '资金'],
    ['H原成交', '成交'],
    ['H原权益', '权益'],
    ['H原分析', '分析'],
    ['H账户', '账户'],
    ['H收益', '账户收益'],
    ['P原分析', '组合分析'],
    ['原件', '记录'],
    ['原日终', '日终记录'],
    ['原快照', '日终记录'],
    ['原收益', '收益记录'],
    ['原行情', '行情'],
    ['原证券身份', '证券代码'],
    ['请到H显式处理', '请在账户页面更新日终'],
    ['UNKNOWN', '未分类'],
  ];
  return replacements.reduce((text, [from, to]) => text.split(from).join(to), value);
}
