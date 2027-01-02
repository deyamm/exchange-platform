package com.exchange.platform.research.service;

import com.exchange.platform.research.api.response.AccountDailyValuationView;
import java.time.LocalDate;

/** 日常账户按交易日持续维护，行情失败保留账务依据。 */
public interface AccountDailyValuationService {
    /** 读取最近已截止交易日的维护状态。 */
    AccountDailyValuationView status(String accountId);

    /** 重新维护已截止的交易日，与自动任务共用去重和恢复规则。 */
    void retry(String accountId);

    /** 顺序补齐已过截止时刻的交易日。 */
    void maintain(String accountId, LocalDate through);
}
