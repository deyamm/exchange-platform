package com.exchange.platform.research.service.impl;

import com.exchange.platform.research.service.AccountService;
import com.exchange.platform.research.service.HistoricalAccountFactsService;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.entity.AccountEvent;
import com.exchange.platform.research.entity.AccountOrder;
import com.exchange.platform.research.mapper.AccountEventMapper;
import com.exchange.platform.research.mapper.AccountOrderMapper;
import com.exchange.platform.research.service.support.HistoricalAccountState;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** H所属只读适配：原委托/成交与资金依据，不重新估值、不执行到期同步。 */
@Service
public class HistoricalAccountFactsServiceImpl implements HistoricalAccountFactsService {
    private final HistoricalAccountState state;
    private final AccountOrderMapper orders;
    private final AccountEventMapper events;
    private final ObjectMapper json;

    /** 只消费本域表；B通过此边界读取，不直接访问H账表。 */
    public HistoricalAccountFactsServiceImpl(HistoricalAccountState state, AccountOrderMapper orders,
            AccountEventMapper events, ObjectMapper json) {
        this.state = state;
        this.orders = orders;
        this.events = events;
        this.json = json;
    }

    /** 终结后仍可读取，锁内完整固定有界原事实；超限明确拒绝。 */
    @Override
    @Transactional(readOnly = true)
    public JsonNode read(AccountService.HistoricalContext context, String accountId) {
        state.account(context, accountId, true);
        if (Boolean.TRUE.equals(state.binding(accountId, false).getActive())) {
            throw new BusinessException(40901, "原分析仅接受已终结历史账户");
        }
        List<AccountOrder> originalOrders = orders.selectList(new QueryWrapper<AccountOrder>()
                .eq("account_id", accountId).orderByAsc("effective_date", "submitted_at", "id").last("LIMIT 20001"));
        List<AccountEvent> originalEvents = events.selectList(new QueryWrapper<AccountEvent>()
                .eq("account_id", accountId).orderByAsc("business_time", "created_at", "id").last("LIMIT 20001"));
        if (originalOrders.size() > 20000 || originalEvents.size() > 20000) {
            throw new BusinessException(40901, "原交易或资金超过20000条边界，未裁剪事实");
        }
        ObjectNode result = json.createObjectNode();
        ArrayNode orderRows = result.putArray("orders");
        for (AccountOrder order : originalOrders) {
            ObjectNode row = orderRows.addObject().put("id", order.getId())
                    .put("assetCode", order.getAssetCode()).put("assetName", order.getAssetName())
                    .put("side", order.getSide()).put("status", order.getStatus())
                    .put("effectiveDate", order.getEffectiveDate().toString())
                    .put("quantity", order.getQuantity().toPlainString())
                    .put("referencePrice", order.getReferencePrice() == null ? null : order.getReferencePrice().toPlainString())
                    .put("fee", order.getFee().toPlainString()).put("reservedCash", order.getReservedCash().toPlainString())
                    .put("diagnostic", order.getDiagnostic()).put("submittedAt", order.getSubmittedAt().toString())
                    .put("processedAt", order.getProcessedAt() == null ? null : order.getProcessedAt().toString());
            row.set("calculation", tree(order.getResultJson()));
        }
        ArrayNode ledger = result.putArray("ledger");
        for (AccountEvent event : originalEvents) {
            ledger.addObject().put("id", event.getId()).put("eventId", event.getEventId())
                    .put("eventType", event.getEventType()).put("relatedId", event.getRelatedId())
                    .put("cashDelta", event.getCashDelta().toPlainString())
                    .put("frozenDelta", event.getFrozenDelta().toPlainString())
                    .put("cashBefore", event.getCashBefore().toPlainString()).put("cashAfter", event.getCashAfter().toPlainString())
                    .put("businessTime", event.getBusinessTime().atOffset(java.time.ZoneOffset.UTC)
                            .withOffsetSameInstant(java.time.ZoneOffset.ofHours(8)).toString());
        }
        return result;
    }

    /** 原JSON只包含H已保存事实，保持十进制文本与显式null。 */
    private JsonNode tree(String value) {
        try {
            return value == null ? json.nullNode() : json.readTree(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException failure) {
            throw new IllegalStateException("H原成交依据无法读取", failure);
        }
    }
}
