package com.exchange.platform.research.service;

import java.util.List;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.StrategyImplementationRegisterRequest;
import com.exchange.platform.research.api.response.StrategyImplementationView;

/** S内置实现的固定版本登记、原读及显式可用性检查。 */
public interface StrategyImplementationService {
    /** 返回受信部署目录，不自动选择最新版。 */
    List<StrategyImplementationRegisterRequest> builtins();

    /** 以固定code/version登记，同版本原字节相同才幂等成功。 */
    StrategyImplementationView register(StrategyImplementationRegisterRequest request);

    /** Internal admission boundary: verify a fresh retained observation before immutable source persistence. */
    StrategyImplementationView retainCandidate(String code, String version, byte[] bytes,
        com.fasterxml.jackson.databind.JsonNode check, com.fasterxml.jackson.databind.JsonNode sampleValues, String source);

    /** Read exact retained content locally; never execute or repair missing bytes. */
    byte[] originalContent(String code, String version);

    /** 有界固定版本目录，只读原元数据。 */
    PageResult<StrategyImplementationView> page(String keyword, String kind, String stage, String source, int pageNo, int pageSize);

    /** 原版本即使失去制品/检查服务仍可读取。 */
    StrategyImplementationView get(String code, String version);

    /** 从SQL原字节执行静态及精确依赖复查，记录观测而不改原定义。 */
    StrategyImplementationView check(String code, String version);
}
