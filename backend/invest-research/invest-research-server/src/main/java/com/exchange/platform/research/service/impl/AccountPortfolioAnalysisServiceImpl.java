package com.exchange.platform.research.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.research.entity.PortfolioPerformanceReport;
import com.exchange.platform.research.mapper.PortfolioPerformanceReportMapper;
import com.exchange.platform.research.service.AccountPortfolioAnalysisService;
import com.exchange.platform.research.service.AccountService;
import com.exchange.platform.research.service.DailyAccountAnalysisFactsService;
import com.exchange.platform.research.service.support.AccountPortfolioIdentity;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** P原分析保存及有界原读；H事实只通过H所属投影消费。 */
@Service
public class AccountPortfolioAnalysisServiceImpl implements AccountPortfolioAnalysisService {
    private final DailyAccountAnalysisFactsService facts;
    private final AccountService accounts;
    private final PortfolioPerformanceReportMapper reports;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final Clock clock;
    private final String riskId;
    private final String riskDaily;

    /** P只接H所属事实投影，风险配置来自服务器。 */
    public AccountPortfolioAnalysisServiceImpl(DailyAccountAnalysisFactsService facts, AccountService accounts,
            PortfolioPerformanceReportMapper reports, DataServiceClient python, ObjectMapper json, Clock clock,
            @Value("${investment.performance.risk-free-config-id:}") String riskId,
            @Value("${investment.performance.risk-free-daily:}") String riskDaily) {
        this.facts = facts;
        this.accounts = accounts;
        this.reports = reports;
        this.python = python;
        this.json = json;
        this.clock = clock;
        this.riskId = riskId;
        this.riskDaily = riskDaily;
    }

    /** 原H收益ID固定条件；唯一P事件身份保证重试不生成第二份结果。 */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.REPEATABLE_READ)
    public JsonNode create(String id, String returnId, String eventId) {
        String accountId = authorize(id);
        if (eventId == null || !eventId.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}")
                || returnId == null || !returnId.matches("[A-Za-z0-9-]{1,64}")) {
            throw new BusinessException(40001, "原收益或分析事件身份非法");
        }
        PortfolioPerformanceReport replay = reports.selectOne(new QueryWrapper<PortfolioPerformanceReport>()
            .eq("portfolio_id", id).eq("event_id", eventId));
        if (replay != null) {
            return replay(replay, returnId);
        }
        ObjectNode plan = facts.read(accountId, returnId).deepCopy();
        plan.put("schemaVersion", 1).put("riskFreeConfigId", riskId.isBlank() ? null : riskId)
            .put("riskFreeDaily", riskDaily.isBlank() ? null : riskDaily);
        if (plan.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 8 * 1024 * 1024) {
            throw new BusinessException(40901, "账户分析原输入超过8MiB，未裁剪事实");
        }
        JsonNode result;
        try {
            result = python.evaluateAccountAnalysis(plan);
            if (result == null || !"account-analysis-v1".equals(result.path("calculationVersion").asText())
                    || result.path("schemaVersion").asInt() != 1 || !"ACCOUNT".equals(result.path("source").asText())
                    || !accountId.equals(result.path("accountId").asText())
                    || !returnId.equals(result.path("returnId").asText())
                    || !plan.at("/returnPlan/startDate").equals(result.path("fromDate"))
                    || !plan.at("/returnPlan/endDate").equals(result.path("toDate"))
                    || !plan.path("sourceStatus").equals(result.path("sourceStatus"))
                    || !plan.path("currency").equals(result.path("currency"))
                    || !plan.at("/returnResult/summary").equals(result.path("summary"))
                    || !plan.at("/returnResult/benchmark").equals(result.path("benchmark"))
                    || result.path("points").size() != plan.at("/returnResult/points").size()
                    || !result.path("structure").isObject() || !result.path("contributions").isObject()
                    || result.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 8 * 1024 * 1024) {
                throw new IllegalArgumentException("账户分析响应契约不匹配");
            }
            for (int i = 0; i < result.path("points").size(); i++) {
                ObjectNode original = plan.at("/returnResult/points").get(i).deepCopy();
                ObjectNode returned = result.path("points").get(i).deepCopy();
                returned.remove("drawdown");
                if (!original.equals(returned)) {
                    throw new IllegalArgumentException("账户收益记录被修改");
                }
            }
        } catch (RuntimeException failure) {
            throw new BusinessException(50303, "账户分析计算暂不可用或原事实不一致，未保存结果");
        }
        PortfolioPerformanceReport row = new PortfolioPerformanceReport();
        row.setId(IdGenerator.generate("PPERF"));
        row.setPortfolioId(id);
        row.setEventId(eventId);
        row.setFromDate(LocalDate.parse(result.path("fromDate").asText()));
        row.setToDate(LocalDate.parse(result.path("toDate").asText()));
        row.setEndSnapshotId(returnId);
        // P保存原结果和必要原引用，不建立第二套账户事实/收益。
        row.setResultJson(result.toString());
        row.setCreatedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        try {
            reports.insert(row);
        } catch (DuplicateKeyException race) {
            PortfolioPerformanceReport saved = reports.currentEvent(id, eventId);
            if (saved == null) {
                throw race;
            }
            return replay(saved, returnId);
        }
        return view(row, true);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public JsonNode get(String id, String reportId) {
        authorize(id);
        PortfolioPerformanceReport row = reports.selectById(reportId);
        if (row == null || !id.equals(row.getPortfolioId())) {
            throw new BusinessException(40401, "账户分析记录不存在");
        }
        return view(row, true);
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<JsonNode> page(String id, int pageNo, int pageSize) {
        authorize(id);
        if (pageNo < 1 || pageSize < 1 || pageSize > 100) {
            throw new BusinessException(40001, "分析分页超限");
        }
        Page<PortfolioPerformanceReport> page = reports.selectPage(new Page<>(pageNo, pageSize),
            new QueryWrapper<PortfolioPerformanceReport>().select("id", "portfolio_id", "event_id", "from_date", "to_date",
                "end_snapshot_id", "created_at").eq("portfolio_id", id).orderByDesc("created_at", "id"));
        return new PageResult<>(pageNo, pageSize, page.getTotal(), page.getRecords().stream().map(row -> view(row, false)).toList());
    }

    /** 统一校验派生身份和H实际归属。 */
    private String authorize(String id) {
        String accountId = AccountPortfolioIdentity.accountId(id);
        accounts.get(accountId);
        return accountId;
    }

    /** 同事件只能引用同一H原收益。 */
    private JsonNode replay(PortfolioPerformanceReport row, String returnId) {
        if (!returnId.equals(row.getEndSnapshotId())) {
            throw new BusinessException(40901, "事件身份已用于其他原收益");
        }
        return view(row, true);
    }

    /** 分页只装配原件摘要，指定原ID才读取完整JSON。 */
    private JsonNode view(PortfolioPerformanceReport row, boolean full) {
        ObjectNode result = json.createObjectNode().put("id", row.getId()).put("portfolioId", row.getPortfolioId())
            .put("eventId", row.getEventId()).put("returnId", row.getEndSnapshotId())
            .put("fromDate", row.getFromDate().toString()).put("toDate", row.getToDate().toString())
            .put("createdAt", row.getCreatedAt().atOffset(ZoneOffset.UTC).toString());
        if (full) {
            try {
                result.set("result", json.readTree(row.getResultJson()));
            } catch (java.io.IOException failure) {
                throw new IllegalStateException("账户分析记录损坏", failure);
            }
        }
        return result;
    }
}
