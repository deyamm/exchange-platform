package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.response.StrategyView;
import com.exchange.platform.research.api.response.StrategyVersionView;
import com.fasterxml.jackson.databind.JsonNode;

/** S-03 publication and history; independent of Runner, accounts and portfolios. */
public interface StrategyVersionService {
    StrategyVersionView publish(String id, String version, long revision);
    StrategyVersionView get(String id, String version);
    PageResult<StrategyVersionView> list(String id, int pageNo, int pageSize);
    JsonNode compare(String id, String left, String right);
    JsonNode check(String id, String version, String environment, String asOf);
    /** Trusted Runner admission; custom code is validated in the formal isolated event, never under a forged HTTP user. */
    JsonNode checkRuntime(String id, String version, String environment, String asOf);
    StrategyView restore(String id, String version, long revision);
    StrategyView copy(String id, String version, String code, String name);
    /** Local gate-held validation before an environment creates a new fixed-version reference. */
    void requireRetained(String versionId);
    /** Gate-held creation check includes enabled root/children and retained original bytes. */
    void requireActiveRetained(String versionId);
    /** Local, non-locking observation for original readers; never calls Python or A/M. */
    boolean retained(String versionId);

}
