package com.exchange.platform.analytics.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import com.exchange.platform.analytics.api.request.StrategyMetricResolveRequest;
import com.exchange.platform.common.core.result.ApiResponse;
import java.util.Map;

/** Read-only A-owned definition and M-owned binding snapshot for S publication. */
@FeignClient(name = "${data-analytics.service-name:data-analytics}", contextId = "strategyMetricClient",
    url = "${analytics.base-url:http://localhost:8081}", path = "/api/v1/analytics/strategy-metrics")
public interface StrategyMetricClient {
    /** Resolves exact logical identities without evaluating data. */
    @PostMapping("/resolve")
    ApiResponse<Map<String, Object>> resolve(@RequestBody StrategyMetricResolveRequest request);
}
