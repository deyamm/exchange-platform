package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest;
import com.exchange.platform.analytics.client.MasterDataClient;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.research.service.support.StrategyRunnerCompiler;
import com.exchange.platform.research.service.support.StrategyRunnerProtocol;
import com.exchange.platform.research.service.support.StrategyRunnerSources;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Trusted-layer invariants use independent numerical expectations and hostile paging responses. */
class StrategyRunnerProtocolTest {
    private final ObjectMapper json = new ObjectMapper();

    /** Custom parameter names never acquire builtin metric or suspension semantics. */
    @Test
    void customParameterVocabularyCannotAuthorizeDataReads() {
        StrategyRunnerCompiler compiler = new StrategyRunnerCompiler(mock(MasterDataClient.class), json);
        ObjectNode versions = json.createObjectNode();
        ObjectNode fixed = versions.putObject("ROOT").putObject("snapshot");
        ObjectNode effective = fixed.putObject("effective").put("mode", "STAGE");
        effective.putObject("events").putObject("DECISION").put("unit", "TRADING_DAY").put("interval", 1);
        ObjectNode stages = effective.putObject("stages");
        ObjectNode implementations = fixed.putObject("implementations");
        for (String stage : List.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK")) {
            stages.putObject(stage).putObject("values").put("metric-code", "NOT_A_METRIC")
                .put("basis-metric", "NOT_A_DATA_AUTHORITY").put("include-suspended", false);
            implementations.putObject(stage).put("validator", "isolated-python-v1");
        }
        fixed.putArray("closure");
        ObjectNode event = json.createObjectNode().put("versionId", "ROOT").put("eventType", "DECISION");
        ObjectNode calendar = json.createObjectNode();
        calendar.putArray("rows");
        StrategyRunnerCompiler.Inputs inputs = compiler.metricPlans(versions, json.createArrayNode(), json.createArrayNode(), calendar,
            "custom", LocalDateTime.parse("2026-12-24T18:00:00"), event, json.createObjectNode());
        assertThat(inputs.plans()).isEmpty();
        assertThat(inputs.referenceAssets()).isEmpty();
        assertThat(compiler.suspensionRequired(versions, "ROOT", "root", event, json.createObjectNode(),
            calendar, LocalDateTime.parse("2026-12-24T18:00:00"))).isFalse();
    }

    /** A bounded fixed-version closure must not permit exponential child-state expansion. */
    @Test
    void sharedChildGraphExpansionIsBoundedBeforeAnyMarketRead() {
        ObjectNode versions = json.createObjectNode();
        for (int level = 0; level <= 13; level++) {
            for (String suffix : List.of("A", "B")) {
                ObjectNode snapshot = versions.putObject(level + suffix).putObject("snapshot");
                ObjectNode effective = snapshot.putObject("effective").put("mode", "COMPLETE");
                effective.putObject("events").putObject("DECISION").put("interval", 1).put("unit", "TRADING_DAY");
                effective.putObject("template").putObject("values");
                ArrayNode closure = snapshot.putArray("closure");
                if (level < 13) {
                    for (String child : List.of("A", "B")) {
                        closure.addObject().put("id", (level + 1) + child).put("direct", true);
                    }
                }
            }
        }
        StrategyRunnerCompiler compiler = new StrategyRunnerCompiler(mock(MasterDataClient.class), json);
        ObjectNode event = json.createObjectNode().put("versionId", "0A").put("eventType", "DECISION");
        ObjectNode calendar = json.createObjectNode();
        calendar.putArray("rows");
        assertThatThrownBy(() -> compiler.metricPlans(versions, json.createArrayNode(), json.createArrayNode(), calendar,
            "fixture", LocalDateTime.parse("2026-12-24T18:00:00"), event, json.createObjectNode()))
            .isInstanceOf(BusinessException.class).hasMessageContaining("展开路径超限");
    }

    /** Exact weights/cash are checked without normalizing an illegal returned configuration. */
    @Test
    void rejectsExtraPrecisionOverweightNegativeAndIncorrectCash() {
        ObjectNode configuration = json.createObjectNode().put("exposure", "0.8").put("cashWeight", "0.2").put("allCash", false);
        configuration.putObject("weights").put("000001.SZ", "0.2").put("600000.SH", "0.6");
        Set<String> targets = Set.of("000001.SZ", "600000.SH");
        StrategyRunnerProtocol.verifyConfiguration(configuration, targets);
        for (String weight : List.of("0.2000000000000000001", "-0.2", "NaN", "1.000000000000000001")) {
            ObjectNode invalid = configuration.deepCopy();
            ((ObjectNode) invalid.path("weights")).put("000001.SZ", weight);
            assertThatThrownBy(() -> StrategyRunnerProtocol.verifyConfiguration(invalid, targets)).isInstanceOf(BusinessException.class);
        }
        configuration.put("cashWeight", "0.3");
        assertThatThrownBy(() -> StrategyRunnerProtocol.verifyConfiguration(configuration, targets)).isInstanceOf(BusinessException.class);
    }

    /** A full implementation may validly return all cash, including an empty target map. */
    @Test
    void emptyConfigurationMustExplicitlyBeAllCash() {
        ObjectNode configuration = json.createObjectNode().put("exposure", "0").put("cashWeight", "1").put("allCash", true);
        configuration.putObject("weights");
        StrategyRunnerProtocol.verifyConfiguration(configuration, Set.of());
        configuration.put("allCash", false);
        assertThatThrownBy(() -> StrategyRunnerProtocol.verifyConfiguration(configuration, Set.of())).isInstanceOf(BusinessException.class);
    }

    /** A paging interface is a transport: it must not silently become Top50 or a partial second batch. */
    @Test
    void completeUniverseCrossesTwoHundredAndRejectsMissingOrRepeatedPages() {
        MasterDataClient client = mock(MasterDataClient.class);
        List<Map<String, Object>> stocks = new ArrayList<>();
        ArrayNode canonical = json.createArrayNode();
        for (int index = 1; index <= 301; index++) {
            Map<String, Object> stock = Map.of("assetCode", String.format("%06d.SZ", index), "exchangeCode", "SZSE",
                "currencyCode", "CNY", "listDate", "2000-01-01");
            stocks.add(stock);
            ObjectNode normalized = json.valueToTree(stock);
            normalized.putNull("delistDate");
            canonical.add(normalized);
        }
        org.mockito.Mockito.doAnswer(invocation -> {
            PublishedMasterDataQueryRequest request = invocation.getArgument(0);
            int offset = (request.pageNo() - 1) * 200;
            return ApiResponse.success(new PageResult<>(request.pageNo(), 200, 301,
                stocks.subList(offset, Math.min(offset + 200, stocks.size()))), "fixture");
        }).when(client).publishedRows(any());
        StrategyRunnerCompiler compiler = new StrategyRunnerCompiler(client, json);
        ArrayNode evidence = json.createArrayNode();
        evidence.addObject().put("source", "MASTERDATA:MARKET_ASSET_STOCK")
            .put("definitionHash", StrategyRunnerProtocol.hash(canonical));
        assertThat(compiler.assets(evidence, LocalDateTime.parse("2026-12-24T18:00:00"))).hasSize(301);
        org.mockito.Mockito.doAnswer(invocation -> {
            PublishedMasterDataQueryRequest request = invocation.getArgument(0);
            return ApiResponse.success(new PageResult<>(request.pageNo(), 200, 301,
                request.pageNo() == 1 ? stocks.subList(0, 200) : List.of()), "fixture");
        }).when(client).publishedRows(any());
        assertThatThrownBy(() -> compiler.assets(evidence, LocalDateTime.parse("2026-12-24T18:00:00")))
            .isInstanceOf(BusinessException.class).hasMessageContaining("缺页");
        org.mockito.Mockito.doAnswer(invocation -> {
            PublishedMasterDataQueryRequest request = invocation.getArgument(0);
            return ApiResponse.success(new PageResult<>(request.pageNo(), 200, 301,
                stocks.subList(0, request.pageNo() == 1 ? 200 : 101)), "fixture");
        }).when(client).publishedRows(any());
        assertThatThrownBy(() -> compiler.assets(evidence, LocalDateTime.parse("2026-12-24T18:00:00")))
            .isInstanceOf(BusinessException.class).hasMessageContaining("重复");
    }

    /** No checked production interval is fabricated by the absence of a deployment manifest. */
    @Test
    void missingSourceEvidenceCannotAuthorizeHistoricalRead() {
        StrategyRunnerSources sources = new StrategyRunnerSources("", json);
        assertThatThrownBy(() -> sources.read(LocalDateTime.parse("2026-12-24T18:00:00")))
            .isInstanceOf(BusinessException.class).hasMessageContaining("覆盖证据");
    }
}
