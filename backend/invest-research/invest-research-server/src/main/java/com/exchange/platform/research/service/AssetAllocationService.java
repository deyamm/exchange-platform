package com.exchange.platform.research.service;

import com.exchange.platform.research.api.request.AssetAllocationRequest;
import com.exchange.platform.research.api.response.AssetAllocationView;

/** 研究组合当前资产配置，不产生目标、持仓或不可变版本。 */
public interface AssetAllocationService {

    /** 没有配置时返回null；已保存配置读取不依赖来源服务。 */
    AssetAllocationView get(long portfolioId);

    /** 只解析及校验，不写入；保存时仍会重新解析和复核。 */
    AssetAllocationView validate(long portfolioId, AssetAllocationRequest request);

    /** 校验后原子替换当前配置，过期请求失败且保留旧快照。 */
    AssetAllocationView save(long portfolioId, AssetAllocationRequest request);
}
