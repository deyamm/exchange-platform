package com.exchange.platform.research.service;

import com.exchange.platform.research.api.response.AccountReturnView;
import com.exchange.platform.research.api.response.AccountSnapshotView;
import com.exchange.platform.research.api.response.AccountView;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.OffsetDateTime;

/** B-03受信尝试驱动，不是B多日调度/异步控制或公开历史HTTP。 */
public interface BacktestAccountService {
    /** 从原不可变计划初始化唯一H账户与固定S实例；同身份安全重试。 */
    JsonNode initialize(String taskId, String attemptId);

    /** 原绑定及账户只读，终结后不复活旧实例。 */
    JsonNode original(String taskId, String attemptId);

    /** 推进单个受信时点，H负责权益先于到期成交。 */
    void advance(String taskId, String attemptId, OffsetDateTime time);

    /** 采用S策略决策，H复核实例、版本与尝试。 */
    JsonNode adopt(String taskId, String attemptId, OffsetDateTime time, String decisionId);

    /** 在精确逻辑收盘推进后保存H原日终。 */
    AccountSnapshotView close(String taskId, String attemptId, OffsetDateTime time);

    /** 对已形成区间保存H历史收益，含原INITIAL基线。 */
    AccountReturnView returns(String taskId, String attemptId, OffsetDateTime time, String eventId);

    /** 终结使H/S旧身份失效；不释放B原制品保护。 */
    void terminate(String taskId, String attemptId, OffsetDateTime time);
}
