package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.AccountReturnRequest;
import com.exchange.platform.research.api.response.AccountReturnView;
import java.time.LocalDate;

/** D2日常自定义账户收益分析，不开放历史受控身份的普通HTTP入口。 */
public interface AccountReturnService {
    /** 查询包含首日收益的区间，不新增报告或推动账务。 */
    AccountReturnView query(String accountId, LocalDate start, LocalDate end);

    /** 最近一年内已维护的日终区间，无记录返回空。 */
    AccountReturnView latest(String accountId);

    /** 显式计算并保存包含首日收益的区间，同事件重试返回结果。 */
    AccountReturnView calculate(String accountId, AccountReturnRequest request);

    /** 受信历史调用包含原初始化资金原点；不暴露普通HTTP。 */
    AccountReturnView calculateHistorical(AccountService.HistoricalContext context, String accountId, AccountReturnRequest request);

    /** 终结后仍可按原尝试读取已保存收益，无远程调用。 */
    AccountReturnView historical(AccountService.HistoricalContext context, String accountId, String returnId);

    /** 分页读取原分析摘要，不重取行情或自动重算。 */
    PageResult<AccountReturnView> page(String accountId, int pageNo, int pageSize);

    /** 读取输入和结果并核验当前每日指针，不替换旧金额。 */
    AccountReturnView get(String accountId, String returnId);
}
