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
import com.exchange.platform.research.service.support.ReportResultCheck;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** P原分析保存及有界读取；H事实只通过H所属投影消费。 */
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

    /** 唯一事件身份保证重试不新增报告。 */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.REPEATABLE_READ)
    public JsonNode create(String id, LocalDate from, LocalDate to, String eventId, JsonNode expectedResult) {
        return analyze(id, from, to, eventId, expectedResult);
    }

    /** 普通查询没有报告写入。 */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public JsonNode query(String id, LocalDate from, LocalDate to) {
        return analyze(id, from, to, null, null);
    }

    /** 日期条件由H统一校验，保存时使用事件身份去重。 */
    private JsonNode analyze(String id, LocalDate from, LocalDate to, String eventId, JsonNode expectedResult) {
        String accountId = authorize(id);
        if (from == null || to == null || from.isAfter(to)
                || eventId != null && !eventId.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}")) {
            throw new BusinessException(40001, "请选择有效分析区间");
        }
        if (eventId != null) {
            PortfolioPerformanceReport replay = reports.selectOne(new QueryWrapper<PortfolioPerformanceReport>()
                    .eq("portfolio_id", id).eq("event_id", eventId));
            if (replay != null) {
                return replay(replay, from, to);
            }
        }
        ObjectNode plan = facts.read(accountId, from, to).deepCopy();
        plan.put("schemaVersion", 1).put("riskFreeConfigId", riskId.isBlank() ? null : riskId)
            .put("riskFreeDaily", riskDaily.isBlank() ? null : riskDaily);
        if (plan.toString().getBytes(StandardCharsets.UTF_8).length > 8 * 1024 * 1024) {
            throw new BusinessException(40901, "账户分析原输入超过8MiB，未裁剪事实");
        }
        JsonNode result;
        try {
            result = python.evaluateAccountAnalysis(plan);
            if (result == null || !"account-analysis-v1".equals(result.path("calculationVersion").asText())
                    || result.path("schemaVersion").asInt() != 1 || !"ACCOUNT".equals(result.path("source").asText())
                    || !accountId.equals(result.path("accountId").asText())
                    || !plan.path("returnId").equals(result.path("returnId"))
                    || !plan.at("/returnPlan/startDate").equals(result.path("fromDate"))
                    || !plan.at("/returnPlan/endDate").equals(result.path("toDate"))
                    || !plan.path("sourceStatus").equals(result.path("sourceStatus"))
                    || !plan.path("currency").equals(result.path("currency"))
                    || !plan.at("/returnResult/summary").equals(result.path("summary"))
                    || !plan.at("/returnResult/benchmark").equals(result.path("benchmark"))
                    || result.path("points").size() != plan.at("/returnResult/points").size()
                    || !result.path("structure").isObject() || !result.path("contributions").isObject()
                    || result.toString().getBytes(StandardCharsets.UTF_8).length > 8 * 1024 * 1024) {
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
            throw new BusinessException(50303, "账户分析计算暂不可用或账务事实不一致，未保存结果");
        }
        if (eventId == null) {
            ObjectNode preview = json.createObjectNode().putNull("id").put("portfolioId", id)
                    .putNull("returnId").put("fromDate", from.toString()).put("toDate", to.toString())
                    .put("createdAt", clock.instant().atOffset(ZoneOffset.ofHours(8)).toString());
            preview.set("result", result);
            return preview;
        }
        ReportResultCheck.verify(expectedResult, result);
        PortfolioPerformanceReport row = new PortfolioPerformanceReport();
        row.setId(IdGenerator.generate("PPERF"));
        row.setPortfolioId(id);
        row.setEventId(eventId);
        row.setFromDate(LocalDate.parse(result.path("fromDate").asText()));
        row.setToDate(LocalDate.parse(result.path("toDate").asText()));
        row.setEndSnapshotId(null);
        // P保存已保存结果和必要引用，不建立第二套账户事实/收益。
        row.setResultJson(result.toString());
        row.setCreatedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        try {
            reports.insert(row);
        } catch (DuplicateKeyException race) {
            PortfolioPerformanceReport saved = reports.currentEvent(id, eventId);
            if (saved == null) {
                throw race;
            }
            return replay(saved, from, to);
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

    /** 同一事件只能保存同一区间。 */
    private JsonNode replay(PortfolioPerformanceReport row, LocalDate from, LocalDate to) {
        if (!from.equals(row.getFromDate()) || !to.equals(row.getToDate())) {
            throw new BusinessException(40901, "事件身份已用于其他分析区间");
        }
        return view(row, true);
    }

    /** 分页只装配记录摘要，指定记录编号才读取完整JSON。 */
    private JsonNode view(PortfolioPerformanceReport row, boolean full) {
        ObjectNode result = json.createObjectNode().put("id", row.getId()).put("portfolioId", row.getPortfolioId())
            .put("eventId", row.getEventId()).put("returnId", row.getEndSnapshotId())
            .put("fromDate", row.getFromDate().toString()).put("toDate", row.getToDate().toString())
            .put("createdAt", row.getCreatedAt().atOffset(ZoneOffset.UTC).toString());
        if (full) {
            try {
                result.set("result", json.readTree(row.getResultJson()));
            } catch (IOException failure) {
                throw new IllegalStateException("账户分析记录损坏", failure);
            }
        }
        return result;
    }
}
