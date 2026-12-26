package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.response.BacktestAttemptView;
import com.fasterxml.jackson.databind.JsonNode;

/** B is the historical clock/control owner; H owns accounting and S owns strategy execution. */
public interface BacktestExecutionService {
    /** First start or explicit failed/cancelled retry, fixed to the caller-observed previous attempt. */
    BacktestAttemptView start(String taskId, JsonNode request);

    /** Cancellation is idempotent and does not roll back committed H trades. */
    BacktestAttemptView cancel(String taskId, String attemptId);

    /** Read a scoped original without calling data or calculation services. */
    BacktestAttemptView get(String taskId, String attemptId);

    /** Bounded original attempts for one task, newest first. */
    PageResult<BacktestAttemptView> list(String taskId, int pageNo, int pageSize);

    /** Bounded original boundary receipts and exact S/H references, oldest first. */
    PageResult<JsonNode> events(String taskId, String attemptId, int pageNo, int pageSize);

    /** Polls durable work once; no checkpoint or expired attempt is ever resumed. */
    void work();

    /** Independent heartbeat/recovery while a worker waits on remote calculation. */
    void maintain();
}
