package com.exchange.platform.collection.api.response.execution;

import lombok.Data;

/** 数据集的结构化时间事实，不包含人工维护的算法能力。 */
@Data
public class DatasetTemporalMetadataView {
    private String category;
    private String unit;
    private Integer interval;
    private String timeField;
    private String availableTimeField;
    private String revisionField;
}
