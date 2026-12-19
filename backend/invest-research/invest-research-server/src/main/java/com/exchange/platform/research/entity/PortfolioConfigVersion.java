package com.exchange.platform.research.entity;

import lombok.Data;

/** 资产或构建配置的不可变版本，仅由确认事务新增。 */
@Data
public class PortfolioConfigVersion {
    private Long id;
    private Long portfolioId;
    private String configurationJson;
    private String evidenceJson;
}
