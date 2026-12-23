package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** H收益事实只追加；源版本失效由读取时比对指针说明，不修改原结果。 */
@Getter
@Setter
@TableName("research_account_return")
public class AccountReturn {
    @TableId
    private String id;
    private String accountId;
    private String eventId;
    private LocalDate startDate;
    private LocalDate endDate;
    private String benchmarkCode;
    private String inputJson;
    private String resultJson;
    private LocalDateTime createdAt;
}
