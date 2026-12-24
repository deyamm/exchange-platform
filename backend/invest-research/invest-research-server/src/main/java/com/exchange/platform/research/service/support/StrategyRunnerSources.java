package com.exchange.platform.research.service.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.exchange.platform.common.core.exception.BusinessException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Server-owned coverage evidence, opt-in until actual source intervals have been checked.
 * This is deployment evidence, never a product request or an inferred content snapshot.
 */
@Component
public class StrategyRunnerSources {
    private final String evidenceFile;
    private final ObjectMapper json;

    /** Reuses research deployment configuration; no new store or infrastructure. */
    public StrategyRunnerSources(@Value("${strategy.runner.coverage-file:}") String evidenceFile, ObjectMapper json) {
        this.evidenceFile = evidenceFile;
        this.json = json.copy().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
    }

    /** Reads fresh bounded evidence at each computation; missing evidence explicitly refuses execution. */
    public ArrayNode read(LocalDateTime logicalTime) {
        if (evidenceFile.isBlank()) {
            throw new BusinessException(40001, "尚未配置可信历史来源覆盖证据");
        }
        try {
            Path file = Path.of(evidenceFile);
            if (Files.size(file) > 262144) {
                throw new IOException("oversized coverage evidence");
            }
            JsonNode root = json.readTree(Files.readAllBytes(file));
            if (!root.isArray() || root.isEmpty() || root.size() > 202) {
                throw new IOException("invalid coverage evidence");
            }
            Set<String> sources = new HashSet<>();
            for (JsonNode item : root) {
                if (!item.isObject() || !StrategyDeclarationRules.keys(item).equals(Set.of("source", "start", "through",
                        "watermark", "evidenceId", "definitionHash", "revisionPolicy"))
                        || !sources.add(item.path("source").asText()) || item.path("evidenceId").asText().isBlank()
                        || !item.path("definitionHash").asText().matches("[a-f0-9]{64}")
                        || !Set.of("IMMUTABLE", "VISIBLE_REVISIONS").contains(item.path("revisionPolicy").asText())) {
                    throw new IOException("invalid source identity");
                }
                LocalDate start = LocalDate.parse(item.path("start").asText());
                LocalDate through = LocalDate.parse(item.path("through").asText());
                LocalDateTime watermark = LocalDateTime.parse(item.path("watermark").asText());
                if (start.isAfter(logicalTime.toLocalDate()) || through.isBefore(logicalTime.toLocalDate())
                        || watermark.isBefore(logicalTime)) {
                    throw new BusinessException(40001, "来源覆盖或水位不足:" + item.path("source").asText());
                }
            }
            return (ArrayNode) root;
        } catch (IOException | java.time.DateTimeException invalid) {
            throw new BusinessException(40001, "可信历史来源覆盖证据不可读取或格式非法");
        }
    }

    /** Returns the unique source assertion; callers compare its exact definition identity. */
    public static ObjectNode require(ArrayNode coverage, String source) {
        for (JsonNode item : coverage) {
            if (source.equals(item.path("source").asText())) {
                return (ObjectNode) item;
            }
        }
        throw new BusinessException(40001, "缺少来源覆盖证据:" + source);
    }
}
