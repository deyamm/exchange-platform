package com.exchange.platform.research.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.api.response.AccountReturnView;
import com.exchange.platform.research.api.response.AccountView;
import com.exchange.platform.research.entity.AccountAction;
import com.exchange.platform.research.entity.AccountEvent;
import com.exchange.platform.research.entity.AccountOrder;
import com.exchange.platform.research.mapper.AccountActionMapper;
import com.exchange.platform.research.mapper.AccountEventMapper;
import com.exchange.platform.research.mapper.AccountOrderMapper;
import com.exchange.platform.research.service.AccountReturnService;
import com.exchange.platform.research.service.AccountService;
import com.exchange.platform.research.service.AccountSnapshotService;
import com.exchange.platform.research.service.DailyAccountAnalysisFactsService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** H持有原资金事件与证券归属；投影不补取行情、不同步账务。 */
@Service
public class DailyAccountAnalysisFactsServiceImpl implements DailyAccountAnalysisFactsService {
    private final AccountReturnService returns;
    private final AccountService accounts;
    private final AccountEventMapper events;
    private final AccountOrderMapper orders;
    private final AccountActionMapper actions;
    private final ObjectMapper json;
    private final AccountSnapshotService snapshots;

    /** 仅依赖H所属读取和映射，不运行账务同步。 */
    public DailyAccountAnalysisFactsServiceImpl(AccountReturnService returns, AccountService accounts,
            AccountEventMapper events, AccountOrderMapper orders, AccountActionMapper actions, ObjectMapper json,
            AccountSnapshotService snapshots) {
        this.returns = returns;
        this.accounts = accounts;
        this.events = events;
        this.orders = orders;
        this.actions = actions;
        this.json = json;
        this.snapshots = snapshots;
    }

    /** 日期查询直接消费日终事实。 */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public JsonNode read(String accountId, LocalDate start, LocalDate end) {
        return project(accountId, returns.query(accountId, start, end));
    }

    /** 收益查询与报告回看共用H事实归属核对。 */
    private JsonNode project(String accountId, AccountReturnView original) {
        AccountView account = accounts.get(accountId);
        ObjectNode result = json.createObjectNode().put("accountId", accountId)
            .put("currency", account.currency()).put("returnId", original.id())
            .put("sourceStatus", original.status()).put("sourceDiagnostic", original.diagnostic());
        JsonNode plan = tree(original.inputJson());
        result.set("returnPlan", plan);
        result.set("returnResult", tree(original.resultJson()));
        ArrayNode originalSnapshots = result.putArray("snapshots");
        for (JsonNode snapshot : plan.path("snapshots")) {
            originalSnapshots.add(json.valueToTree(snapshots.get(accountId, snapshot.path("snapshotId").asText())));
        }
        List<AccountEvent> ledger = events.selectList(new QueryWrapper<AccountEvent>().eq("account_id", accountId).last("LIMIT 20001"));
        List<AccountOrder> trades = orders.selectList(new QueryWrapper<AccountOrder>().eq("account_id", accountId)
            .eq("status", "FILLED").last("LIMIT 20001"));
        List<AccountAction> rights = actions.selectList(new QueryWrapper<AccountAction>().eq("account_id", accountId).last("LIMIT 20001"));
        if (ledger.size() > 20000 || trades.size() > 20000 || rights.size() > 20000) {
            throw new BusinessException(40901, "H分析原事件超过20000行边界，未裁剪事实");
        }
        Map<String, AccountEvent> byId = ledger.stream().collect(Collectors.toMap(AccountEvent::getId, Function.identity()));
        Map<String, AccountOrder> byOrder = trades.stream().collect(Collectors.toMap(AccountOrder::getId, Function.identity()));
        Map<String, AccountAction> byAction = rights.stream().collect(Collectors.toMap(AccountAction::getSourceKey, Function.identity()));
        ArrayNode movements = result.putArray("movements");
        for (JsonNode event : plan.path("events")) {
            String type = event.path("eventType").asText();
            if (!List.of("SETTLEMENT", "TRADE_PROCEEDS", "DIVIDEND").contains(type)) {
                continue;
            }
            AccountEvent row = byId.get(event.path("id").asText());
            if (row == null || !type.equals(row.getEventType()) || row.getCashDelta().compareTo(new BigDecimal(event.path("cashDelta").asText())) != 0
                    || tree(row.getResultJson()).path("version").asLong() != event.path("version").asLong()) {
                throw new BusinessException(50301, "H原资金事件身份/数值不匹配");
            }
            // 买入补预留可能以orderId-F结算；仍归原orderId，不按事件字符串猜标的。
            String reference = row.getRelatedId();
            AccountOrder order = byOrder.get(reference);
            if (order == null && reference != null && reference.endsWith("-F")) {
                order = byOrder.get(reference.substring(0, reference.length() - 2));
            }
            AccountAction action = byAction.get(reference);
            String code;
            String fee = "0.00";
            if ("DIVIDEND".equals(type)) {
                if (action == null || new BigDecimal(tree(action.getResultJson()).at("/result/cashCredit").asText())
                        .compareTo(row.getCashDelta()) != 0) {
                    throw new BusinessException(50301, "H原权益资金未核对");
                }
                code = action.getAssetCode();
            } else {
                if (order == null || !"FILLED".equals(order.getStatus())
                        || new BigDecimal(tree(order.getResultJson()).at("/result/cashDelta").asText())
                            .compareTo(row.getCashDelta()) != 0) {
                    throw new BusinessException(50301, "H原成交资金未核对");
                }
                code = order.getAssetCode();
                fee = order.getFee().toPlainString();
            }
            movements.addObject().put("eventId", row.getId()).put("version", event.path("version").asLong())
                .put("eventType", type).put("assetCode", code).put("cashDelta", row.getCashDelta().toPlainString())
                .put("fee", fee).put("referenceId", reference);
        }
        return result;
    }

    /** 原依据损坏显式失败，不能用空JSON掩盖来源异常。 */
    private JsonNode tree(String value) {
        try {
            return json.readTree(value);
        } catch (IOException failure) {
            throw new IllegalStateException("H原分析依据损坏", failure);
        }
    }
}
