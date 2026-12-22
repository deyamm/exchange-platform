package com.exchange.platform.research.entity;

import lombok.Getter;
import lombok.Setter;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableId;

/** H本域持久化事实；不直接作为HTTP输入输出。 */
@Getter
@Setter
@TableName("research_account")
public class Account {
    @TableId
    private String id;
    private String ownerId;
    private String code;
    private String name;
    private String description;
    private String accountType;
    private String managementMode;
    private String taskId;
    private String attemptId;
    private String createEventId;
    private String createPayload;
    private String benchmarkCode;
    private String benchmarkName;
    private String status;
    private String currency;
    private java.math.BigDecimal initialCash;
    private java.math.BigDecimal cash;
    private java.math.BigDecimal frozen;
    private java.math.BigDecimal shares;
    private Integer segment;
    private String valuationKind;
    private java.time.LocalDate securitiesDate;
    private String securitiesDiagnostic;
    private Long version;
    private java.time.LocalDateTime businessTime;
    private java.time.LocalDateTime createdAt;
    private java.time.LocalDateTime updatedAt;
}
