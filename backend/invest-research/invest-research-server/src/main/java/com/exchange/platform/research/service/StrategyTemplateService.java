package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.response.StrategyTemplateView;
import com.exchange.platform.research.api.request.StrategyTemplateRegisterRequest;
import java.util.List;

/** S-02固定模板登记、查询及实现可用性观察入口。 */
public interface StrategyTemplateService {
    /** 返回服务端受信固定候选身份。 */
    List<StrategyTemplateRegisterRequest> builtins();
    /** 检查已登记S-04原实现，再原子提交模板固定快照。 */
    StrategyTemplateView register(StrategyTemplateRegisterRequest request);
    /** Internal admission creates a fixed template from an already checked implementation in the same transaction. */
    StrategyTemplateView retainCandidate(String code, String version, String description,
        com.exchange.platform.research.api.response.StrategyImplementationView implementation);
    /** 按模板类型、阶段、来源及资产/环境/事件能力有界分页。 */
    PageResult<StrategyTemplateView> page(String keyword, String kind, String stage, String source, String capability, int pageNo, int pageSize);
    /** 返回原版本定义与当前独立诊断，不调用Python。 */
    StrategyTemplateView get(String code, String version);
    /** 通过S-04显式检查原制品及依赖，不更新模板快照。 */
    StrategyTemplateView check(String code, String version);
}
