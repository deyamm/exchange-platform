package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Java/Python消费同一份独立预期样本，验证声明契约及18位精度边界。 */
class StrategyDeclarationRulesTest {
    /** 每条成功/拒绝场景独立报告，不能由Python结论代替Java复核。 */
    @TestFactory
    Stream<DynamicTest> declarationCases() throws Exception {
        JsonNode cases = new ObjectMapper().readTree(Path.of("../../../contracts/examples/strategy-declarations-v1.json").toFile());
        return java.util.stream.StreamSupport.stream(cases.spliterator(), false).map(sample -> DynamicTest.dynamicTest(
            sample.path("name").asText(), () -> {
                if (sample.path("valid").asBoolean()) {
                    assertThatCode(() -> StrategyDeclarationRules.validate(sample.path("declaration"), "builtin-selection", "1.0.0")).doesNotThrowAnyException();
                } else {
                    assertThatThrownBy(() -> StrategyDeclarationRules.validate(sample.path("declaration"), "builtin-selection", "1.0.0")).isInstanceOf(IllegalArgumentException.class);
                }
            }));
    }
}
