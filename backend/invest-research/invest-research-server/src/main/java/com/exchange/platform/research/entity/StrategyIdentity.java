package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** Stable editable strategy identity; template and implementation versions remain separate facts. */
@Getter
@Setter
@TableName("research_strategy")
public class StrategyIdentity {
    @TableId
    private String id;
    private String code;
    private String name;
    private String description;
    private String styleTagsJson;
    private String methodTagsJson;
    private String status;
    private String mode;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

}
