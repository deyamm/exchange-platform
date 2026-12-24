package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.service.support.StrategyDraftRules;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

/** Uses production fixed definitions to verify draft absence and precise entered-value semantics. */
class StrategyDraftRulesTest {
    private final ObjectMapper json = new ObjectMapper();

    /** Draft gaps do not materialize defaults or lose explicit false/zero/empty values. */
    @Test
    void missingAndExplicitFalseZeroEmptyAreDifferent() throws Exception {
        JsonNode selection = json.readTree("{\"include-suspended\":false,\"universe\":[],\"excluded-targets\":[]}");
        assertThat(validate("selection", selection)).isEmpty();
        assertThat(selection.size()).isEqualTo(3);
        assertThat(validate("position", json.readTree("{\"target-exposure\":\"0\",\"fixed-weights\":[]}"))).isEmpty();
        assertThat(validate("complete", json.createObjectNode()).toString()).contains("COMPLETE.universe");
        assertThatThrownBy(() -> validate("complete", json.readTree("{\"universe\":[]}"))).isInstanceOf(BusinessException.class);
        JsonNode definition = json.readTree("[{\"code\":\"text\",\"type\":\"STRING\",\"required\":true,\"missingPolicy\":\"REJECT\",\"minLength\":0}]");
        ArrayNode missing = json.createArrayNode();
        StrategyDraftRules.validate(json.readTree("{\"text\":\"\"}"), definition, "TEST", "", missing);
        assertThat(missing).isEmpty();
    }

    /** Decimal text uses original arbitrary precision and the fixed min/max names. */
    @Test
    void exactDecimalBoundsAndStrictNumericTypes() throws Exception {
        validate("position", json.readTree("{\"target-exposure\":\"0.999999999999999999\"}"));
        for (String value : new String[] {"\"1.000000000000000001\"", "\"-0.000000000000000001\"", "1", "true", "null", "\"1e-1\"", "\"NaN\""}) {
            assertThatThrownBy(() -> validate("position", json.readTree("{\"target-exposure\":" + value + "}")))
                .isInstanceOf(BusinessException.class);
        }
        for (String value : new String[] {"0", "251", "\"1\"", "true", "1.1", "9007199254740992"}) {
            assertThatThrownBy(() -> validate("timing", json.readTree("{\"lookback-days\":" + value + "}")))
                .isInstanceOf(BusinessException.class);
        }
    }

    /** Filled nested unknowns are invalid; incomplete structured conditions preserve diagnostic paths. */
    @Test
    void nestedConditionsRejectUnknownAndRetainMissingPaths() throws Exception {
        ArrayNode missing = validate("selection", json.readTree("{\"admission-conditions\":[{\"metric-code\":\"price\"}]}"));
        assertThat(missing.toString()).contains("admission-conditions[0].operator", "admission-conditions[0].threshold");
        assertThatThrownBy(() -> validate("selection", json.readTree("{\"ranking\":{\"sql\":\"select 1\"}}")))
            .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> validate("selection", json.readTree("{\"markets\":[\"UNKNOWN\"]}")))
            .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> validate("selection", json.readTree("{\"universe\":[\"\"]}")))
            .isInstanceOf(BusinessException.class);
    }

    /** Mixed AND/OR is retained structurally and never evaluated as an investment algorithm. */
    @Test
    void mixedConditionsAreStoredWithoutChoosingIssue010Semantics() throws Exception {
        JsonNode values = json.readTree("{\"filter-conditions\":[{\"metric-code\":\"a\",\"operator\":\"GT\",\"threshold\":\"0\",\"connector\":\"AND\"},"
            + "{\"metric-code\":\"b\",\"operator\":\"LT\",\"threshold\":\"0\",\"connector\":\"OR\"}]}");
        assertThat(validate("selection", values)).isEmpty();
        assertThat(values.path("filter-conditions").get(1).path("connector").asText()).isEqualTo("OR");
    }

    /** Known business contradictions fail, but an incomplete parameter dependency remains a draft gap. */
    @Test
    void knownCrossParameterContradictionsAndIncompleteDependencies() throws Exception {
        assertThatThrownBy(() -> validate("exit-risk", json.readTree("{\"min-exposure\":\"0.8\",\"max-exposure\":\"0.7\"}")))
            .isInstanceOf(BusinessException.class);
        assertThat(validate("position", json.readTree("{\"allocation-method\":\"SCORE\"}")).toString()).contains("basis-metric");
        assertThatThrownBy(() -> validate("position", json.readTree("{\"target-exposure\":\"0.5\",\"fixed-weights\":[{\"target-code\":\"SH:1\",\"weight\":\"0.500000000000000001\"}]}")))
            .isInstanceOf(BusinessException.class);
    }

    /** Composite draft references are fixed and unique; publication existence/closure still belongs to G4. */
    @Test
    void compositeReferenceAndBudgetRulesUseExactDecimals() throws Exception {
        validate("composite", json.readTree("{\"children\":[{\"strategy-code\":\"a\",\"version\":\"1.0.0\",\"budget-weight\":\"0.999999999999999999\"}]}"));
        assertThatThrownBy(() -> validate("composite", json.readTree("{\"children\":[{\"strategy-code\":\"a\",\"version\":\"latest\",\"budget-weight\":\"1\"}]}")))
            .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> validate("composite", json.readTree("{\"children\":[{\"strategy-code\":\"a\",\"version\":\"1.0.0\",\"budget-weight\":\"0.8\"},{\"strategy-code\":\"b\",\"version\":\"1.0.0\",\"budget-weight\":\"0.200000000000000001\"}]}")))
            .isInstanceOf(BusinessException.class);
    }

    /** Resolves actual checked-in definitions rather than a mirror of the validator implementation. */
    private ArrayNode validate(String suffix, JsonNode values) throws Exception {
        JsonNode catalog = json.readTree(Files.readString(Path.of("src/main/resources/strategy_templates/builtin-v1.json")));
        for (JsonNode template : catalog) {
            if (("template-" + suffix).equals(template.path("templateCode").asText())) {
                ArrayNode missing = json.createArrayNode();
                StrategyDraftRules.validate(values, template.path("parameters"), "COMPLETE", template.path("capabilities").path("validator").asText(), missing);
                return missing;
            }
        }
        throw new IllegalArgumentException(suffix);
    }
}
