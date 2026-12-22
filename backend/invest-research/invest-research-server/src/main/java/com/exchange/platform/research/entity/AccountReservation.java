package com.exchange.platform.research.entity;

import lombok.Getter;
import lombok.Setter;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableId;

/** H本域持久化事实；不直接作为HTTP输入输出。 */
@Getter
@Setter
@TableName("research_account_reservation")
public class AccountReservation {
    @TableId
    private String id;
    private String accountId;
    private String reservationId;
    private java.math.BigDecimal amount;
    private java.math.BigDecimal settledAmount;
    private String status;
    private java.time.LocalDateTime createdAt;
    private java.time.LocalDateTime updatedAt;
}
