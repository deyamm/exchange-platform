package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import lombok.Data;

/** 显式确认产生的不可变理论目标，不持有实际账户状态。 */
@Data
public class PortfolioTargetSnapshot {
    private Long id;
    private Long portfolioId;
    private String previewId;
    private Long assetConfigVersion;
    private Long buildConfigVersion;
    private Long generation;
    private String masterJson;
    private String calculationJson;
    private LocalDateTime confirmedAt;
}
