package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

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
    private BigDecimal cashDelta;
    private BigDecimal frozenDelta;
    private BigDecimal cashBefore;
    private BigDecimal cashAfter;
    private BigDecimal sharesBefore;
    private BigDecimal sharesAfter;
    private Integer segment;
    private LocalDateTime businessTime;
    private LocalDate effectiveDate;
    private String calculationJson;
    private String resultJson;
    private LocalDateTime createdAt;
}
