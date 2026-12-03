package com.exchange.platform.analytics.api.request;

import lombok.Data;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.common.core.enums.MarketAssetType;

/**
 * 标签定义及标的标签的分页查询条件，默认只查询当前有效结果。
 */
@Data
public class TagQueryRequest {
    private String keyword;
    private MarketAssetType targetType;
    private String targetCode;
    private String category;
    private CommonStatus status;

    /**
     * 管理来源筛选：规则、手工或两者都有；不直接判断标的是否命中。
     */
    private String sourceType;

    /**
     * 标的标签汇总状态；空字符串表示查询全部状态。
     */
    private String state = "ACTIVE";
    private Integer pageNo = 1;
    private Integer pageSize = 20;
}
