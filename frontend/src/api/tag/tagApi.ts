/** 标签 API：定义管理、手工来源和保存证据共用分析服务的响应协议。 */
import http from '/@/utils/http';
import type { PageResult } from '/@/types/common';
import type { TagDefinition, TagQuery, TaggedTarget, TagSource } from '/@/types/tag';
import type { TargetRef } from '/@/types/targetScope';

const base = '/api/v1/analytics/tags';
const url = (code: string) => `${base}/${encodeURIComponent(code)}`;
/** 按管理筛选条件分页查询共享标签。 */
export const queryTags = (params: TagQuery): Promise<PageResult<TagDefinition>> => http.get(base, { params });
/** 查询单个标签公共定义。 */
export const getTag = (code: string): Promise<TagDefinition> => http.get(url(code));
/** 保存标签公共定义，不在此接口提交具体标的描述。 */
export const saveTag = (data: TagDefinition): Promise<TagDefinition> => http.post(base, data);
/** 启停标签并保留来源历史。 */
export const setTagStatus = (code: string, status: string): Promise<TagDefinition> =>
    http.post(`${url(code)}/status`, { status });
/** 删除从未使用的标签。 */
export const deleteTag = (code: string): Promise<void> => http.delete(url(code));
/** 按标签分页读取已合并来源的标的状态。 */
export const queryTagTargets = (code: string, params: TagQuery): Promise<PageResult<TaggedTarget>> =>
    http.get(`${url(code)}/targets`, { params });
/** 按完整标的身份分页读取当前标签。 */
export const queryTargetTags = (params: TagQuery): Promise<PageResult<TaggedTarget>> =>
    http.get('/api/v1/analytics/target-tags', { params });
/** 按需展开来源，编码经 URL 转义且标的类型作为独立参数传递。 */
export const queryTagSources = (
    code: string,
    target: TargetRef,
    pageNo = 1,
    pageSize = 20
): Promise<PageResult<TagSource>> =>
    http.get(`${url(code)}/targets/${encodeURIComponent(target.targetCode)}/sources`, {
        params: { targetType: target.targetType, pageNo, pageSize },
    });
/** 读取保存的计算证据快照，避免页面使用当前值重写历史依据。 */
export const getTagEvidence = (code: string, id: number): Promise<Record<string, any>> =>
    http.get(`${url(code)}/sources/${id}/evidence`);
/** 分页查询标签关联的规则。 */
export const queryTagRules = (code: string, pageNo = 1, pageSize = 20): Promise<PageResult<any>> =>
    http.get(`${url(code)}/rules`, { params: { pageNo, pageSize } });
/** 批量保存手工来源及标的特征，后端负责全量校验和原子提交。 */
export const saveManualTags = (
    code: string,
    data: {
        targets: Pick<TargetRef, 'targetType' | 'targetCode'>[];
        featureDescription?: string;
        judgementBasis?: string;
        reviewAt?: string | null;
    }
): Promise<{ processed: number }> => http.post(`${url(code)}/manual-targets`, data);
/** 只删除指定完整标的身份的手工贡献，规则贡献继续独立生效。 */
export const removeManualTag = (code: string, target: TargetRef): Promise<void> =>
    http.delete(`${url(code)}/manual-targets/${encodeURIComponent(target.targetCode)}`, {
        params: { targetType: target.targetType },
    });
