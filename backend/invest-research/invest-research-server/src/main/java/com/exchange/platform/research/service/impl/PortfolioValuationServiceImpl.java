package com.exchange.platform.research.service.impl;

import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.PortfolioValuationPlan;
import com.exchange.platform.data.client.dto.PortfolioValuationResult;
import com.exchange.platform.research.api.request.PortfolioValuationRequest;
import com.exchange.platform.research.api.response.PortfolioSnapshotView;
import com.exchange.platform.research.api.response.PortfolioValuationRunView;
import com.exchange.platform.research.api.response.PortfolioValuationStateView;
import com.exchange.platform.research.entity.Portfolio;
import com.exchange.platform.research.entity.PortfolioConfiguration;
import com.exchange.platform.research.entity.PortfolioSnapshot;
import com.exchange.platform.research.entity.PortfolioValuationAttempt;
import com.exchange.platform.research.mapper.PortfolioConfigurationMapper;
import com.exchange.platform.research.mapper.PortfolioConfigurationMemberMapper;
import com.exchange.platform.research.mapper.PortfolioMapper;
import com.exchange.platform.research.mapper.PortfolioSnapshotMapper;
import com.exchange.platform.research.mapper.PortfolioValuationAttemptMapper;
import com.exchange.platform.research.service.PortfolioValuationService;
import com.exchange.platform.research.service.support.AccountPortfolioIdentity;
import com.exchange.platform.research.service.support.DailyValuationSchedule;
import com.exchange.platform.research.service.support.PortfolioValuationData;
import com.exchange.platform.research.service.support.PublishedTradingCalendar;
import com.exchange.platform.research.service.support.TradingDayWindow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 每日同主档锁事务；只追加快照，远端读取/计算失败不留下半日结果。 */
@Service
public class PortfolioValuationServiceImpl implements PortfolioValuationService {
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private final PortfolioMapper portfolios;
    private final PortfolioConfigurationMapper configurations;
    private final PortfolioConfigurationMemberMapper members;
    private final PortfolioSnapshotMapper snapshots;
    private final PortfolioValuationAttemptMapper attempts;
    private final PublishedTradingCalendar calendar;
    private final PortfolioValuationData data;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final DailyValuationSchedule schedule;

    /** 远端组件均为只读；本地日事务不声称跨服务写入回滚。 */
    public PortfolioValuationServiceImpl(PortfolioMapper portfolios, PortfolioConfigurationMapper configurations,
            PortfolioConfigurationMemberMapper members, PortfolioSnapshotMapper snapshots,
            PublishedTradingCalendar calendar, PortfolioValuationData data, DataServiceClient python,
            ObjectMapper json, Clock clock, PlatformTransactionManager transactionManager,
            PortfolioValuationAttemptMapper attempts,
            DailyValuationSchedule schedule) {
        this.schedule = schedule;
        this.portfolios = portfolios;
        this.configurations = configurations;
        this.members = members;
        this.snapshots = snapshots;
        this.attempts = attempts;
        this.calendar = calendar;
        this.data = data;
        this.python = python;
        this.json = json;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** {@inheritDoc} */
    @Override
    public PortfolioValuationRunView calculate(String id, PortfolioValuationRequest request) {
        AccountPortfolioIdentity.requireIndependent(id);
        validateRequest(request);
        require(id);
        LocalDateTime started = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        int calculated = 0;
        String diagnostic = null;
        boolean complete = false;
        try {
            // 有界请求一次最多推进90个交易日；每次持锁后重新选下一个日期，跨实例不重复累乘。
            for (int day = 0; day < 90; day++) {
                Boolean written = transaction.execute(status -> calculateDay(id, request));
                if (!Boolean.TRUE.equals(written)) {
                    complete = true;
                    break;
                }
                calculated++;
                if (request.revisesSnapshotId() != null) {
                    complete = true;
                    break;
                }
            }
        } catch (BusinessException failure) {
            if (calculated == 0) {
                recordAttempt(id, request, started, 0, false, failure.getMessage());
                throw failure;
            }
            diagnostic = failure.getMessage();
        } catch (DataAccessException failure) {
            recordAttempt(id, request, started, calculated, false, "快照事务失败，请核对数据库后重试");
            throw new BusinessException(50303, "快照事务失败，当日未提交；请核对数据库后重试");
        }
        PortfolioSnapshot latest = snapshots.latest(id);
        if (!complete && diagnostic == null) {
            diagnostic = "本次已达到90个交易日，请继续按顺序补算";
        }
        if (calculated > 0 || !complete || diagnostic != null) {
            recordAttempt(id, request, started, calculated, complete, diagnostic);
        }
        return new PortfolioValuationRunView(calculated, latest == null ? null : latest.getTradeDate(), complete, diagnostic);
    }

    /** 日事务失败后单独保存执行诊断，不把失败与历史成功混为一条记录。 */
    private void recordAttempt(String id, PortfolioValuationRequest request, LocalDateTime started,
            int calculated, boolean complete, String diagnostic) {
        PortfolioValuationAttempt attempt = new PortfolioValuationAttempt();
        attempt.setId(IdGenerator.generate("PVAL"));
        attempt.setPortfolioId(id);
        attempt.setThroughDate(request.throughDate());
        attempt.setStartedAt(started);
        attempt.setFinishedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        attempt.setCalculatedDays(calculated);
        attempt.setComplete(complete);
        attempt.setDiagnostic(diagnostic == null ? null : diagnostic.substring(0, Math.min(2000, diagnostic.length())));
        transaction.executeWithoutResult(status -> attempts.insert(attempt));
    }

    /** 日期上限以服务器已收盘时点守卫，不计算未来或当日未收盘行情。 */
    private void validateRequest(PortfolioValuationRequest request) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), SHANGHAI);
        if (request == null || request.throughDate() == null || request.throughDate().isAfter(now.toLocalDate())
                || clock.instant().isBefore(schedule.cutoff(request.throughDate()))
                || request.revisesSnapshotId() != null && (request.reason() == null || request.reason().isBlank())
                || request.reason() != null && request.reason().length() > 500) {
            throw new BusinessException(40001, "估值截止日须已收盘；显式修订须指定快照及不超过500字符的原因");
        }
    }

    /** 主档锁同时与发布/调仓/归档串行，配置、前序及截止均在锁内复核。 */
    private boolean calculateDay(String id, PortfolioValuationRequest request) {
        Portfolio portfolio = portfolios.lockById(id);
        if (portfolio == null) {
            throw new BusinessException(40401, "组合不存在");
        }
        if (!("CUSTOM".equals(portfolio.getPortfolioType()) || "STRATEGY".equals(portfolio.getPortfolioType()))
                || !"INDEPENDENT".equals(portfolio.getSource())) {
            throw new BusinessException(40903, "仅独立组合使用理论估值");
        }
        List<PortfolioConfiguration> accepted = configurations.history(id).stream()
            .filter(configuration -> "ACCEPTED".equals(configuration.getState())).toList();
        if (accepted.isEmpty()) {
            throw new BusinessException(40903, "尚无有效发布配置，不能生成成功估值");
        }
        LocalDate cutoff = "ARCHIVED".equals(portfolio.getStatus()) ? portfolio.getValuationCutoffDate() : request.throughDate();
        if (cutoff == null) {
            return false;
        }
        LocalDate through = cutoff.isBefore(request.throughDate()) ? cutoff : request.throughDate();
        PortfolioSnapshot latest = snapshots.latest(id);
        PortfolioSnapshot revised = null;
        LocalDate start;
        if (request.revisesSnapshotId() != null) {
            revised = snapshots.current(id, request.throughDate());
            if (revised == null || !request.revisesSnapshotId().equals(revised.getId())) {
                throw new BusinessException(40904, "修订快照已变化，请重新读取当前有效记录");
            }
            start = revised.getTradeDate();
            if (start.isAfter(through)) {
                throw new BusinessException(40903, "不能修订归档截止之后的日期");
            }
        } else {
            start = latest == null ? accepted.get(0).getEffectiveDate() : latest.getTradeDate().plusDays(1);
            if (start.isAfter(through)) {
                return false;
            }
        }
        TradingDayWindow.Day day = nextDay(start, through);
        if (day == null) {
            return false;
        }
        LocalDate date = day.date();
        if (latest != null && revised == null && !latest.getTradeDate().equals(day.previousTradingDate())) {
            throw new BusinessException(50301, "BD-01 " + date + " 前交易日链与最近快照不一致");
        }
        PortfolioConfiguration effective = accepted.stream().filter(configuration -> !configuration.getEffectiveDate().isAfter(date))
            .reduce((first, second) -> second).orElseThrow(() -> new BusinessException(40903, "估值日没有有效配置"));
        PortfolioSnapshot previous = snapshots.current(id, day.previousTradingDate());
        if (previous == null && !date.equals(accepted.get(0).getEffectiveDate())) {
            throw new BusinessException(50303, "P-04 " + date + " 缺少前交易日有效快照 " + day.previousTradingDate());
        }
        PortfolioValuationResult prior = previous == null ? null : result(previous);
        PortfolioValuationPlan plan = data.plan(effective, members.members(effective.getId()), date, day.previousTradingDate(), prior);
        PortfolioValuationResult output = evaluate(plan);
        PortfolioSnapshot snapshot = new PortfolioSnapshot();
        snapshot.setId(IdGenerator.generate("PSNP"));
        snapshot.setPortfolioId(id);
        snapshot.setTradeDate(date);
        snapshot.setRevision(snapshots.nextRevision(id, date));
        snapshot.setCurrentSlot(date);
        snapshot.setConfigurationId(effective.getId());
        snapshot.setPreviousSnapshotId(previous == null ? null : previous.getId());
        snapshot.setRevisesSnapshotId(revised == null ? null : revised.getId());
        snapshot.setRevisionReason(revised == null ? null : request.reason().trim());
        snapshot.setNetValue(new BigDecimal(output.netValue()));
        snapshot.setDailyReturn(new BigDecimal(output.dailyReturn()));
        snapshot.setInputJson(serialize(plan));
        snapshot.setResultJson(serialize(output));
        snapshot.setCreatedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        if (revised != null) {
            // 新结果完全就绪才更换有效链；插入失败时失效动作和新结果一起回滚。
            snapshots.invalidateFrom(id, date, snapshot.getId());
        }
        snapshots.insert(snapshot);
        return true;
    }

    /** 逐自然日核对日历；遇缺日即失败，不跳过未知日期猜下一交易日。 */
    private TradingDayWindow.Day nextDay(LocalDate start, LocalDate through) {
        Map<LocalDate, TradingDayWindow.Day> days = calendar.read(start, true);
        TradingDayWindow.Day prior = null;
        for (int offset = 0; offset < TradingDayWindow.MAX_DAYS; offset++) {
            LocalDate date = start.plusDays(offset);
            if (date.isAfter(through)) {
                return null;
            }
            TradingDayWindow.Day day = days.get(date);
            if (day == null || day.open() && day.previousTradingDate() == null) {
                throw new BusinessException(50301, "BD-01 " + date + " 日历或前序缺失");
            }
            if (prior != null && !Objects.equals(prior.open() ? prior.date() : prior.previousTradingDate(), day.previousTradingDate())) {
                throw new BusinessException(50301, "BD-01 " + date + " 日历前序链不一致");
            }
            if (day.open()) {
                return day;
            }
            prior = day;
        }
        throw new BusinessException(50301, "BD-01 未找到有界范围内交易日");
    }

    /** 校验返回身份、版本及必要数值；保留Python的缺失诊断，不接受部分成功。 */
    private PortfolioValuationResult evaluate(PortfolioValuationPlan plan) {
        try {
            PortfolioValuationResult output = python.evaluatePortfolio(plan);
            if (output == null || output.schemaVersion() != 1 || !"p-theory-v1".equals(output.calculationVersion())
                    || !plan.tradeDate().equals(output.tradeDate()) || !plan.previousDate().equals(output.previousDate())
                    || !plan.configurationId().equals(output.configurationId()) || output.members() == null
                    || output.members().size() != plan.members().size() || output.evidence() == null
                    || new BigDecimal(output.netValue()).signum() <= 0) {
                throw new BusinessException(50303, "P-04 Python结果身份/版本/数值不匹配");
            }
            validateOutput(plan, output);
            return output;
        } catch (BusinessException failure) {
            throw failure;
        } catch (FeignException failure) {
            String detail = failure.status() == 422 ? failure.contentUTF8() : "Python服务不可用";
            throw new BusinessException(50303, "P-04 " + plan.tradeDate() + " 数据/计算未就绪：" + detail);
        } catch (RuntimeException failure) {
            throw new BusinessException(50303, "P-04 " + plan.tradeDate() + " 计算返回无效");
        }
    }

    /** 仅核对协议身份、精度和价值对账，不在Java重写Python收益算法。 */
    private void validateOutput(PortfolioValuationPlan plan, PortfolioValuationResult output) {
        BigDecimal sum = decimal(output.cashValue(), false);
        decimal(output.cashWeight(), false);
        decimal(output.equalNetValue(), false);
        decimal(output.dailyReturn(), true);
        if (output.equalObservation() != !plan.members().isEmpty()
                || output.equalObservation() != (output.equalReturn() != null)) {
            throw new IllegalArgumentException("invalid equal observation");
        }
        if (output.equalReturn() != null) {
            decimal(output.equalReturn(), true);
        }
        String previousNav = plan.previous() == null ? "1" : plan.previous().netValue();
        if (decimal(output.previousNetValue(), false).compareTo(new BigDecimal(previousNav)) != 0) {
            throw new IllegalArgumentException("invalid predecessor NAV");
        }
        for (int index = 0; index < plan.members().size(); index++) {
            PortfolioValuationPlan.Member member = plan.members().get(index);
            PortfolioValuationResult.Position position = output.members().get(index);
            if (!member.assetCode().equals(position.assetCode()) || !member.assetName().equals(position.assetName())
                    || decimal(position.configuredWeight(), false).compareTo(new BigDecimal(member.weight())) != 0) {
                throw new IllegalArgumentException("invalid member identity");
            }
            sum = sum.add(decimal(position.endValue(), false));
            decimal(position.beginValue(), false);
            decimal(position.currentWeight(), false);
            decimal(position.dailyReturn(), true);
            decimal(position.theoreticalUnits(), false);
            for (String price : List.of(position.previousClose(), position.referencePrice(), position.close())) {
                if (decimal(price, false).signum() <= 0) {
                    throw new IllegalArgumentException("nonpositive price");
                }
            }
        }
        if (sum.compareTo(decimal(output.netValue(), false)) != 0) {
            throw new IllegalArgumentException("snapshot value does not reconcile");
        }
    }

    /** P本次存储精度为DECIMAL(38,18)，拒绝静默截断和无效符号。 */
    private BigDecimal decimal(String value, boolean signed) {
        BigDecimal parsed = new BigDecimal(value);
        if (parsed.scale() > 18 || parsed.precision() - parsed.scale() > 20 || !signed && parsed.signum() < 0) {
            throw new IllegalArgumentException("invalid Decimal output");
        }
        return parsed;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public PortfolioValuationStateView state(String id, int pageNo, int pageSize) {
        AccountPortfolioIdentity.requireIndependent(id);
        require(id);
        int page = Math.max(1, pageNo);
        int size = Math.max(1, Math.min(100, pageSize));
        PortfolioSnapshot latest = snapshots.latest(id);
        PortfolioValuationAttempt attempt = attempts.latest(id);
        List<PortfolioSnapshotView> records = snapshots.history(id, (page - 1L) * size, size).stream().map(this::view).toList();
        return new PortfolioValuationStateView(latest == null ? null : view(latest),
            new PageResult<>(page, size, snapshots.countHistory(id), records),
            attempt == null ? null : new PortfolioValuationStateView.Attempt(attempt.getThroughDate(),
                attempt.getFinishedAt().toInstant(ZoneOffset.UTC), attempt.getCalculatedDays(),
                attempt.getComplete(), attempt.getDiagnostic()));
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(readOnly = true)
    public PortfolioSnapshotView get(String id, String snapshotId) {
        AccountPortfolioIdentity.requireIndependent(id);
        require(id);
        PortfolioSnapshot snapshot = snapshots.selectById(snapshotId);
        if (snapshot == null || !id.equals(snapshot.getPortfolioId())) {
            throw new BusinessException(40401, "组合快照不存在");
        }
        return view(snapshot);
    }

    /** 读取取不依赖市场服务、当前草稿或重算。 */
    private PortfolioSnapshotView view(PortfolioSnapshot snapshot) {
        Map<String, Object> output = json.convertValue(result(snapshot), new TypeReference<Map<String, Object>>() { });
        return new PortfolioSnapshotView(snapshot.getId(), snapshot.getTradeDate(), snapshot.getRevision(),
            snapshot.getConfigurationId(), snapshot.getPreviousSnapshotId(), snapshot.getRevisesSnapshotId(),
            snapshot.getCurrentSlot() != null, snapshot.getInvalidatedBy(), snapshot.getRevisionReason(),
            snapshot.getCreatedAt().toInstant(ZoneOffset.UTC), output);
    }

    /** 主档必须存在，但历史查询不受归档限制。 */
    private void require(String id) {
        if (portfolios.selectById(id) == null) {
            throw new BusinessException(40401, "组合不存在");
        }
    }

    /** 旧原输出反序列化失败明确报告，不用最新数据修补。 */
    private PortfolioValuationResult result(PortfolioSnapshot snapshot) {
        try {
            return json.readValue(snapshot.getResultJson(), PortfolioValuationResult.class);
        } catch (JsonProcessingException failure) {
            throw new BusinessException(50303, "快照格式无效：" + snapshot.getId());
        }
    }

    /** 完整保存此次受信计划和原输出，后续源变化不改变它们。 */
    private String serialize(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new BusinessException(50303, "快照序列化失败");
        }
    }
}
