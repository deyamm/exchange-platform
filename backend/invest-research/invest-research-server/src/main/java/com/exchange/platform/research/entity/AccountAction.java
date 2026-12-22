package com.exchange.platform.research.entity;

import lombok.Getter;
import lombok.Setter;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableId;

/** H所属证券原事实/当前账务；写入必须持有账户行锁。 */
@Getter
@Setter
@TableName("research_account_action")
public class AccountAction {
    @TableId
    private String id;
    private String accountId;
    private String assetCode;
    private String sourceKey;
    private java.time.LocalDate exDate;
    private String sourceJson;
    private String resultJson;
    private java.time.LocalDateTime createdAt;
}
