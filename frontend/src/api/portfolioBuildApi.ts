import http from '/@/utils/http';
import type { PortfolioBuildRequest, PortfolioBuildPreview, PortfolioBuildConfirmation } from '/@/types/portfolioBuild';

/** 服务端预览是确认凭证，浏览器不回传目标计算结果。 */
const base = (id: number) => `/api/v1/research/portfolios/${id}/build-previews`;
/** 预览保留完整检查和真实行业证据。 */
export const previewPortfolioBuild = (id: number, data: PortfolioBuildRequest): Promise<PortfolioBuildPreview> => http.post(base(id), data);
/** 服务端负责过期/世代/幂等验证。 */
export const confirmPortfolioBuild = (id: number, previewId: string): Promise<PortfolioBuildConfirmation> =>
	http.post(`${base(id)}/${encodeURIComponent(previewId)}/confirm`);
