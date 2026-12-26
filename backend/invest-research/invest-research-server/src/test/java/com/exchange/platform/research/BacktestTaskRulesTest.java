package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.*;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.exchange.platform.research.service.support.BacktestTaskRules;
import com.exchange.platform.common.core.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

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
}
