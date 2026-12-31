package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.api.response.StrategyVersionView;
import com.exchange.platform.research.entity.BacktestTask;
import com.exchange.platform.research.mapper.BacktestTaskMapper;
import com.exchange.platform.research.service.StrategyRunnerService;
import com.exchange.platform.research.service.StrategyVersionService;
import com.exchange.platform.research.service.impl.BacktestTaskServiceImpl;
import com.exchange.platform.research.service.support.AccountBenchmarkResolver;
import com.exchange.platform.research.service.support.BacktestTaskRules;
import com.exchange.platform.research.service.support.PublishedTradingCalendar;
import com.exchange.platform.research.service.support.StrategyRunnerCompiler;
import com.exchange.platform.research.service.support.StrategyRunnerSources;
import com.exchange.platform.research.service.support.TradingDayWindow;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

/** Independent boundary examples follow H money precision and literal historical dates. */
class BacktestTaskRulesTest {
    private final ObjectMapper json = new ObjectMapper();

    /** Exact business input for deterministic historical-date tests. */
    private ObjectNode valid() {
        return json.createObjectNode().put("requestKey", "b01-test-key").put("strategyId", "SV-1")
                .put("version", "1.0.0").put("startDate", "2026-12-01").put("endDate", "2026-12-24")
                .put("initialCapital", "9007199254740993.01");
    }

    /** Accept valid decimal text without changing the submitted capital or dates. */
    @Test
    void preservesExactMoneyAndLiteralCalendarEndpoints() {
        ObjectNode request = valid();
        BacktestTaskRules.validate(request, LocalDate.of(2026, 12, 26));
        assertThat(request.path("initialCapital").asText()).isEqualTo("9007199254740993.01");
        request.put("initialCapital", "0.01");
        BacktestTaskRules.validate(request, LocalDate.of(2026, 12, 26));
    }

    /** Reject numeric coercion, excess precision and values outside positive H capital. */
    @Test
    void rejectsMoneyCoercionScaleAndInvalidDomain() {
        for (String amount : List.of("0", "-1", "0.00", "1.001", "1e2", "01.00", " 1", "NaN", "10000000000000000")) {
            assertThatThrownBy(
                    () -> BacktestTaskRules.validate(valid().put("initialCapital", amount), LocalDate.of(2026, 12, 26)))
                    .as(amount).isInstanceOf(BusinessException.class);
        }
        assertThatThrownBy(
                () -> BacktestTaskRules.validate(valid().put("initialCapital", 1), LocalDate.of(2026, 12, 26)))
                .isInstanceOf(BusinessException.class);
    }

    /** Reject impossible, reversed and incomplete historical date intervals. */
    @Test
    void rejectsImpossibleDatesOrderingAndFutureOrIncompleteDay() {
        for (String value : List.of("2026-02-30", "2026-2-01", "2026-12-26", "2027-01-01")) {
            assertThatThrownBy(
                    () -> BacktestTaskRules.validate(valid().put("endDate", value), LocalDate.of(2026, 12, 26)))
                    .as(value).isInstanceOf(BusinessException.class);
        }
        assertThatThrownBy(
                () -> BacktestTaskRules.validate(valid().put("startDate", "2026-12-25"), LocalDate.of(2026, 12, 26)))
                .isInstanceOf(BusinessException.class);
    }

    /** Reject external controls and distinguish an absent optional identity from null. */
    @Test
    void rejectsOverridesSnapshotsOwnersFloatingVersionsAndNullOptionalIdentity() {
        for (String field : List.of("parameters", "owner", "snapshot", "accountId", "backtestType", "holdings",
                "environment")) {
            assertThatThrownBy(
                    () -> BacktestTaskRules.validate(valid().put(field, "forged"), LocalDate.of(2026, 12, 26)))
                    .as(field).isInstanceOf(BusinessException.class);
        }
        assertThatThrownBy(
                () -> BacktestTaskRules.validate(valid().put("version", "latest"), LocalDate.of(2026, 12, 26)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(
                () -> BacktestTaskRules.validate(valid().putNull("benchmarkCode"), LocalDate.of(2026, 12, 26)))
                .isInstanceOf(BusinessException.class);
    }

    /** 保存准入覆盖真实计划构建及事务之前的失败分支。 */
    private final BacktestTaskMapper tasks = mock(BacktestTaskMapper.class);
    private final StrategyVersionService versions = mock(StrategyVersionService.class);
    private final StrategyRunnerService runner = mock(StrategyRunnerService.class);
    private final StrategyRunnerCompiler compiler = mock(StrategyRunnerCompiler.class);
    private final PublishedTradingCalendar calendars = mock(PublishedTradingCalendar.class);
    private final StrategyRunnerSources sources = mock(StrategyRunnerSources.class);
    private final PlatformTransactionManager manager = mock(PlatformTransactionManager.class);
    private final AccountBenchmarkResolver benchmarks = mock(AccountBenchmarkResolver.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-31T00:00:00Z"), ZoneOffset.UTC);

    private ObjectNode request() {
        return json.createObjectNode().put("requestKey", "save-check-key").put("strategyId", "strategy-1")
                .put("version", "1.0.0").put("startDate", "2026-12-22").put("endDate", "2026-12-23")
                .put("initialCapital", "9007199254740993.01");
    }

    /** Only published inputs are stubbed; production configuration assembly still runs. */
    private BacktestTaskServiceImpl service() {
        ObjectNode snapshot = json.createObjectNode();
        snapshot.putObject("identity").put("id", "strategy-1");
        snapshot.putArray("closure");
        snapshot.putArray("templates").addObject().put("implementationDigest", "a".repeat(64));
        StrategyVersionView version = new StrategyVersionView("version-1", "strategy-1", "1.0.0", 0,
                snapshot, LocalDateTime.of(2026, 12, 1, 0, 0));
        when(versions.get("strategy-1", "1.0.0")).thenReturn(version);
        ObjectNode inspected = json.createObjectNode();
        inspected.putObject("version-1").set("snapshot", snapshot);
        when(runner.inspectConfiguration("strategy-1", "1.0.0", "HISTORICAL_BACKTEST")).thenReturn(inspected);
        ObjectNode calendar = json.createObjectNode();
        var rows = calendar.putArray("rows");
        for (int day = 21; day <= 24; day++) {
            rows.addObject().put("cal_date", "2026-12-" + day).put("is_open", "1")
                    .put("pretrade_date", "2026-12-" + (day == 21 ? 18 : day - 1));
        }
        when(compiler.calendar(LocalDate.of(2026, 12, 21), LocalDate.of(2026, 12, 24))).thenReturn(calendar);
        when(calendars.read(any(LocalDate.class), anyBoolean())).thenReturn(Map.of(
                LocalDate.of(2026, 12, 21), new TradingDayWindow.Day(LocalDate.of(2026, 12, 21), true, LocalDate.of(2026, 12, 18)),
                LocalDate.of(2026, 12, 23), new TradingDayWindow.Day(LocalDate.of(2026, 12, 23), true, LocalDate.of(2026, 12, 22)),
                LocalDate.of(2026, 12, 24), new TradingDayWindow.Day(LocalDate.of(2026, 12, 24), true, LocalDate.of(2026, 12, 23))));
        when(manager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        when(sources.read(any())).thenReturn(json.createArrayNode().add("controlled-source-evidence"));
        return new BacktestTaskServiceImpl(tasks, versions, runner, compiler, calendars, new TradingDayWindow(),
                benchmarks, sources, json, clock, manager, "0.00");
    }

    @Test
    void rejectsUnavailableDependenciesBeforeTransactionAndCanRetrySameRequest() {
        BacktestTaskServiceImpl service = service();
        when(sources.read(any())).thenThrow(new BusinessException(40001, "缺少历史来源覆盖证据"));
        assertThatThrownBy(() -> service.create(request())).isInstanceOf(BusinessException.class)
                .hasMessage("缺少历史来源覆盖证据");
        verifyNoInteractions(manager);
        verify(tasks, never()).lockArtifactGate();
        verify(tasks, never()).insert(any(BacktestTask.class));
        verify(tasks, never()).reference(anyString(), anyString(), anyString());
        doReturn(json.createArrayNode().add("restored-source-evidence")).when(sources).read(any());
        var saved = service.create(request());
        assertThat(saved.request()).isEqualTo(request());
        assertThat(saved.plan().at("/environment/initialCapital").asText()).isEqualTo("9007199254740993.01");
        assertThat(saved.observation().path("dependenciesAvailable").asBoolean()).isTrue();
        assertThat(saved.observation().path("historicalExecutionReady").asBoolean()).isFalse();
        verify(tasks).insert(any(BacktestTask.class));
        verify(tasks).reference(saved.id(), "version-1", "a".repeat(64));
        verify(manager).commit(any());
    }

    @Test
    void rejectsInvalidInputAndMissingPublishedVersionBeforeAnyWrite() {
        BacktestTaskServiceImpl service = service();
        assertThatThrownBy(() -> service.create(request().put("initialCapital", "0")))
                .hasMessageContaining("初始资金须大于0");
        verifyNoInteractions(tasks, manager);
        when(versions.get("strategy-1", "1.0.0")).thenThrow(new BusinessException(40401, "发布版本不存在"));
        assertThatThrownBy(() -> service.create(request())).hasMessage("发布版本不存在");
        verifyNoInteractions(manager);
        verify(tasks, never()).insert(any(BacktestTask.class));
    }

    @Test
    void uncertainSaveReplayReadsSavedTaskWithoutCurrentDependencies() {
        BacktestTaskServiceImpl service = service();
        BacktestTask original = new BacktestTask();
        original.setId("saved-task");
        original.setRequestJson(request().toString());
        original.setStatus("CONFIGURED");
        original.setPlanJson("{}");
        original.setObservationJson("{}");
        when(tasks.byRequest("save-check-key")).thenReturn(original);
        assertThat(service.create(request()).id()).isEqualTo("saved-task");
        verifyNoInteractions(versions, runner, compiler, calendars, sources, manager);
        assertThatThrownBy(() -> service.create(request().put("initialCapital", "1.00")))
                .hasMessageContaining("创建身份");
    }
}
