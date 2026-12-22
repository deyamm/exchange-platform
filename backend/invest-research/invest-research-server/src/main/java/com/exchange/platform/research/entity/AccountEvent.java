package com.exchange.platform.research.entity;

import lombok.Getter;
import lombok.Setter;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableId;

/** H本域持久化事实；不直接作为HTTP输入输出。 */
@Getter
@Setter
@TableName("research_account_event")
public class AccountEvent {
    @TableId
    private String id;
    private String accountId;
    private String eventId;
    private String eventType;
    private String relatedId;
    private String payload;
    private String reason;
    private java.math.BigDecimal cashDelta;
    private java.math.BigDecimal frozenDelta;
    private java.math.BigDecimal cashBefore;
    private java.math.BigDecimal cashAfter;
    private java.math.BigDecimal sharesBefore;
    private java.math.BigDecimal sharesAfter;
    private Integer segment;
    private java.time.LocalDateTime businessTime;
    private String calculationJson;
    private String resultJson;
    private java.time.LocalDateTime createdAt;
}
