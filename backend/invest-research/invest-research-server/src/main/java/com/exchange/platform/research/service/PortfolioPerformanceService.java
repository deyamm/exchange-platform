package com.exchange.platform.research.service;

import java.time.LocalDate;
import com.fasterxml.jackson.databind.JsonNode;

/** P-06表现/P-07贡献的独立组合来源只读编排。 */
public interface PortfolioPerformanceService {
    /** 指定末端原ID时追溯其原前序，否则只读当前有效修订。 */
    JsonNode analyze(String id, LocalDate from, LocalDate to, String endSnapshotId);
}
