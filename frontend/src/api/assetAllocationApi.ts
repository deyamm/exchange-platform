import http from '/@/utils/http';
import type { AssetAllocation, AssetAllocationRequest, AllocationScopeOptions } from '/@/types/assetAllocation';

/** 当前配置读写，保存时由后端重新解析范围，校验结果不作为保存凭证。 */
const base = (id: number) => `/api/v1/research/portfolios/${id}/asset-allocation`;

/** 未配置时返回null，已保存时返回原成员证据。 */
export const getAssetAllocation = (id: number): Promise<AssetAllocation | null> => http.get(base(id));
/** 无写副作用的当前范围与静态约束校验。 */
export const validateAssetAllocation = (id: number, data: AssetAllocationRequest): Promise<AssetAllocation> =>
	http.post(`${base(id)}/validate`, data);
/** 带配置并发号整体替换配置及范围证据。 */
export const saveAssetAllocation = (id: number, data: AssetAllocationRequest): Promise<AssetAllocation> => http.put(base(id), data);
/** 复用A域完整选项出口，绕过旧关注分组选择器的单页回退。 */
export const getAllocationScopeOptions = (): Promise<AllocationScopeOptions> =>
	http.get('/api/v1/analytics/screening/scope-options', { params: { targetType: 'STOCK' } });
