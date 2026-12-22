package com.exchange.platform.research.entity;

import lombok.Getter;
import lombok.Setter;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableId;

/** H所属证券原事实/当前账务；写入必须持有账户行锁。 */
@Getter
@Setter
@TableName("research_account_order")
public class AccountOrder {
    @TableId
    private String id;
    private String accountId;
    private String eventId;
    private String payload;
    private String assetCode;
    private String assetName;
    private String side;
    private java.math.BigDecimal quantity;
    private String status;
    private java.time.LocalDate effectiveDate;
    private java.math.BigDecimal reservedCash;
    private java.math.BigDecimal fee;
    private java.math.BigDecimal referencePrice;
    private String previewJson;
    private String resultJson;
    private String diagnostic;
    private java.time.LocalDateTime submittedAt;
    private java.time.LocalDateTime processedAt;
}
