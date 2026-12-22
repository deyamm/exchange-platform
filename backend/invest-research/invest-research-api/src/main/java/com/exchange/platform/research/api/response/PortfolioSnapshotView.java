package com.exchange.platform.research.api.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

/** 原结果读模型；不向普通页面暴露内部物理绑定。 */
public record PortfolioSnapshotView(String id, LocalDate tradeDate, int revision,
        String configurationId, String previousSnapshotId, String revisesSnapshotId,
        boolean valid, String invalidatedBy, String revisionReason,
        Instant createdAt, Map<String, Object> result) { }
