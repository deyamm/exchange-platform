package com.exchange.platform.research.api.response;

import java.util.List;
import com.exchange.platform.common.core.enums.MarketAssetType;

/** 当前可编辑草稿；不代表已发布或当前生效配置。 */
public record PortfolioDraftView(
        long version,
        List<Member> members,
        String totalWeightPercent,
        String cashWeightPercent,
        boolean validForSubmission,
        List<String> validationErrors) {

    /** 保留精确比例及稳定排序。 */
    public record Member(MarketAssetType assetType, String assetCode, String assetName,
            String weightPercent, int orderIndex) {
    }
}
