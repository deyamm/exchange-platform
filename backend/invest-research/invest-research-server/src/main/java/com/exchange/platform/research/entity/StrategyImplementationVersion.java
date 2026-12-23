package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** S固定实现元数据；无更新/删除产品入口。 */
@Getter
@Setter
@TableName("research_strategy_implementation_version")
public class StrategyImplementationVersion {
    @TableId
    private String id;
    private String implementationCode;
    private String version;
    private String name;
    private String source;
    private String kind;
    private String stage;
    private String digest;
    private String declarationJson;
    private String registrationCheckJson;
    private LocalDateTime createdAt;
}
