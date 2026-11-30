package com.exchange.platform.analytics.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

@Data
@Accessors(chain = true)
@TableName("app_analysis_execution")
public class AnalysisExecution {
    @TableId(type = IdType.AUTO) private Long id;
    private String executionId;
    private Integer resultType;
    private String targetType;
    private Integer schemaVersion;
    private String scopeParamsJson;
    private String metricParamsJson;
    private String executionParamsJson;
    private String resolvedScopeJson;
    private String displayMetadataJson;
    private String resultPayloadJson;
    private Long resultCount;
    private LocalDateTime executedAt;
    private LocalDateTime createdAt;
}
