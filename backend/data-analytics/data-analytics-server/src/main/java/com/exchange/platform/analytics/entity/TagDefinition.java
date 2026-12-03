package com.exchange.platform.analytics.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 共享标签定义，保存名称、适用类型和公共说明；具体标的的判断保存在来源中。
 */
@Data
@Accessors(chain = true)
@TableName("tag_definition")
public class TagDefinition {
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 不可变的业务编码，供规则关联和前端接口使用。
     */
    private String tagCode;
    private String tagName;
    private String targetType;
    private String category;
    private String color;
    private String description;
    private String status;

    /**
     * 每次重新启用时递增，阻止停用前的自动计算结果直接恢复。
     */
    private Long activationVersion;
    private String createdBy;
    private String updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
