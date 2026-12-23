package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.AccountReturnRequest;
import com.exchange.platform.research.api.response.AccountReturnView;

/** D2日常自定义账户收益分析，不开放历史受控身份的普通HTTP入口。 */
public interface AccountReturnService {
    /** 显式计算并保存日终到日终区间，同事件重试返回原结果。 */
    AccountReturnView calculate(String accountId, AccountReturnRequest request);

    /** 分页读取原分析摘要，不重取行情或自动重算。 */
    PageResult<AccountReturnView> page(String accountId, int pageNo, int pageSize);

    /** 原读输入和结果并核验当前每日指针，不替换旧金额。 */
    AccountReturnView get(String accountId, String returnId);
}
