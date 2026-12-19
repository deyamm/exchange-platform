package com.exchange.platform.analytics.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import com.exchange.platform.analytics.api.request.InvestmentScopeRequest;
import com.exchange.platform.analytics.api.response.InvestmentScopeView;
import com.exchange.platform.common.core.result.ApiResponse;

/** 投资业务受控只读范围入口，自动装配沿用analytics-client的包扫描。 */
@FeignClient(name = "${data-analytics.service-name:data-analytics}", contextId = "investmentScopeClient",
        url = "${analytics.base-url:http://localhost:8081}", path = "/api/v1/analytics/investment-scopes")
public interface InvestmentScopeClient {

    /** 重新读取完整当前范围；失效引用和不完整成员明确失败。 */
    @PostMapping("/resolve")
    ApiResponse<InvestmentScopeView> resolve(@RequestBody InvestmentScopeRequest request);
}
