package com.exchange.platform.analytics.service;

import com.exchange.platform.analytics.api.request.InvestmentScopeRequest;
import com.exchange.platform.analytics.api.response.InvestmentScopeView;

/** 提供投资保存前的严格当前范围解析，不改变分析页面的历史解析行为。 */
public interface InvestmentScopeService {

    /** 联合去重、验证发布身份及全部源成员，返回本次读取证据。 */
    InvestmentScopeView resolve(InvestmentScopeRequest request);
}
