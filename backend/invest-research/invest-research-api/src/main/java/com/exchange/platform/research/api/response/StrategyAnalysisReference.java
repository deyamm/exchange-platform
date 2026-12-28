package com.exchange.platform.research.api.response;

import java.time.LocalDate;

/** Saved owner interval identity; neither a newly computed result nor single-decision attribution. */
public record StrategyAnalysisReference(String kind, String id, LocalDate fromDate, LocalDate toDate,
    String attribution) {
}
