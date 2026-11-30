package com.exchange.platform.analytics.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

@Data
@Accessors(chain = true)
@TableName("app_analysis_snapshot")
public class AnalysisSnapshot {
    @TableId private String resultId;
    private String executionId;
    private Integer schemaVersion;
    private String viewStateJson;
    private String viewStateHash;
    private LocalDateTime createdAt;
}
