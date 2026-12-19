package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import lombok.Data;

/** 持久化同次预览输入及结果，写入后只读。 */
@Data
public class PortfolioBuildPreview {
    private String id;
    private Long portfolioId;
    private Long masterRevision;
    private Long allocationRevision;
    private Long baseTargetGeneration;
    private String masterJson;
    private String allocationJson;
    private String scopeJson;
    private String buildJson;
    private String calculationJson;
    private LocalDateTime createdAt;
    private LocalDateTime expiresAt;
}
