package com.exchange.platform.research.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.research.entity.PortfolioPerformanceReport;
import com.exchange.platform.research.mapper.PortfolioMapper;
import com.exchange.platform.research.mapper.PortfolioPerformanceReportMapper;
import com.exchange.platform.research.service.PortfolioPerformanceReportService;
import com.exchange.platform.research.service.PortfolioPerformanceService;
import com.exchange.platform.research.service.support.AccountPortfolioIdentity;
import com.exchange.platform.research.service.support.ReportResultCheck;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 记录冻结当次基准证据、P引用和规则；当前行情变化不改历史。 */
@Service
public class PortfolioPerformanceReportServiceImpl implements PortfolioPerformanceReportService {
    private final PortfolioPerformanceReportMapper reports;
    private final PortfolioMapper portfolios;
    private final PortfolioPerformanceService performance;
    private final ObjectMapper json;
    private final Clock clock;

    /** 同一服务本地事务保存，无外部副作用需要补偿。 */
    public PortfolioPerformanceReportServiceImpl(PortfolioPerformanceReportMapper reports,
            PortfolioMapper portfolios, PortfolioPerformanceService performance, ObjectMapper json, Clock clock) {
        this.reports = reports;
        this.portfolios = portfolios;
        this.performance = performance;
        this.json = json;
        this.clock = clock;
    }

    /** 主档锁只序列化记录创建，唯一键兜底；只读查询不加锁。 */
    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.REPEATABLE_READ)
    public JsonNode create(String id, LocalDate from, LocalDate to, String endSnapshotId, String eventId, JsonNode expectedResult) {
        AccountPortfolioIdentity.requireIndependent(id);
        if (eventId == null || !eventId.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}")) {
            throw new BusinessException(40001, "分析请求身份非法");
        }
        if (portfolios.lockById(id) == null) {
            throw new BusinessException(40401, "组合不存在");
        }
        String end = endSnapshotId == null || endSnapshotId.isBlank() ? null : endSnapshotId;
        PortfolioPerformanceReport replay = reports.selectOne(new QueryWrapper<PortfolioPerformanceReport>()
            .eq("portfolio_id", id).eq("event_id", eventId));
        if (replay != null) {
            if (!Objects.equals(from, replay.getFromDate()) || !Objects.equals(to, replay.getToDate())
                    || !Objects.equals(end, replay.getEndSnapshotId())) {
                throw new BusinessException(40901, "分析请求身份已用于其他条件");
            }
            return view(replay, true);
        }
        JsonNode result = performance.analyze(id, from, to, end);
        ReportResultCheck.verify(expectedResult, result);
        PortfolioPerformanceReport row = new PortfolioPerformanceReport();
        row.setId(IdGenerator.generate("PPERF"));
        row.setPortfolioId(id);
        row.setEventId(eventId);
        row.setFromDate(from);
        row.setToDate(to);
        row.setEndSnapshotId(end);
        row.setResultJson(result.toString());
        row.setCreatedAt(LocalDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC));
        reports.insert(row);
        return view(row, true);
    }

    /** 已保存结果所属校验后原样返回，不调用行情、日历或Python。 */
    @Override
    public JsonNode get(String id, String reportId) {
        AccountPortfolioIdentity.requireIndependent(id);
        PortfolioPerformanceReport row = reports.selectById(reportId);
        if (row == null || !id.equals(row.getPortfolioId())) {
            throw new BusinessException(40401, "分析已保存结果不存在");
        }
        return view(row, true);
    }

    /** 稳定倒序分页，显式列选择避免每页读取大JSON。 */
    @Override
    public PageResult<JsonNode> page(String id, int pageNo, int pageSize) {
        AccountPortfolioIdentity.requireIndependent(id);
        if (pageNo < 1 || pageSize < 1 || pageSize > 100) {
            throw new BusinessException(40001, "分析已保存结果分页非法");
        }
        Page<PortfolioPerformanceReport> page = reports.selectPage(new Page<>(pageNo, pageSize),
            new QueryWrapper<PortfolioPerformanceReport>().select("id", "portfolio_id", "event_id", "from_date",
                "to_date", "end_snapshot_id", "created_at").eq("portfolio_id", id).orderByDesc("created_at", "id"));
        return new PageResult<>(pageNo, pageSize, page.getTotal(),
            page.getRecords().stream().map(row -> view(row, false)).toList());
    }

    /** 审计时间转为明确偏移，历史原数值及current字段均保留当次值。 */
    private JsonNode view(PortfolioPerformanceReport row, boolean full) {
        ObjectNode value = json.createObjectNode().put("id", row.getId()).put("portfolioId", row.getPortfolioId())
            .put("eventId", row.getEventId()).put("fromDate", row.getFromDate().toString())
            .put("toDate", row.getToDate().toString()).put("endSnapshotId", row.getEndSnapshotId())
            .put("createdAt", row.getCreatedAt().atOffset(ZoneOffset.UTC).toString());
        if (full) {
            try {
                value.set("result", json.readTree(row.getResultJson()));
            } catch (JsonProcessingException failure) {
                throw new IllegalStateException("P分析已保存结果损坏", failure);
            }
        }
        return value;
    }
}
