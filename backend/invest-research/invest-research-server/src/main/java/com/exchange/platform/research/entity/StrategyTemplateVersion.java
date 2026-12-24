package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** Immutable S-owned template snapshot; no update or delete endpoint exists. */
@Getter
@Setter
@TableName("research_strategy_template_version")
public class StrategyTemplateVersion {
    @TableId
    private String id;
    private String templateCode;
    private String version;
    private String name;
    private String description;
    private String kind;
    private String stage;
    private String source;
    private String parametersJson;
    private String capabilitiesJson;
    private String implementationCode;
    private String implementationVersion;
    private String implementationDigest;
    private LocalDateTime createdAt;
}
