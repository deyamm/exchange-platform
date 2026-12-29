import { formatQuantity } from './investmentDisplay';
import type { PortfolioDraftMember } from '/@/types/portfolio';

/** 顺序是草稿内容；名称/生成ID不参与比较，50和50.000属于相同精确权重。 */
export function draftContentKey(members: PortfolioDraftMember[]): string {
  return JSON.stringify(
    members.map((member) => [
      member.assetType,
      member.assetCode,
      /^\d+(\.\d{0,12})?$/.test(member.weightPercent)
        ? formatQuantity(member.weightPercent)
        : `invalid:${member.weightPercent}`,
    ]),
  );
}
