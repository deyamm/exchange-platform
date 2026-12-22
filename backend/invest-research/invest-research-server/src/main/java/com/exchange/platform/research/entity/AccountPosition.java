package com.exchange.platform.research.entity;

import lombok.Getter;
import lombok.Setter;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableId;

/** H所属证券原事实/当前账务；写入必须持有账户行锁。 */
@Getter
@Setter
@TableName("research_account_position")
public class AccountPosition {
    @TableId
    private String id;
    private String accountId;
    private String assetCode;
    private String assetName;
    private java.math.BigDecimal quantity;
    private java.math.BigDecimal frozenQuantity;
    private java.math.BigDecimal averageCost;
    private java.math.BigDecimal realizedPnl;
    private java.math.BigDecimal fees;
}
