package com.exchange.platform.research.api.request;

import lombok.Getter;
import lombok.Setter;

/** Bounded runtime filters by identity and status; recorded times are display/sort fields only. */
@Getter
@Setter
public class StrategyRuntimeQuery {
    private String strategyId;
    private String version;
    private String instanceId;
    private String eventId;
    private String status;
    private int pageNo = 1;
    private int pageSize = 20;

    /** Uses long arithmetic even though the public page range is bounded. */
    public long getOffset() {
        return ((long) pageNo - 1) * pageSize;
    }
}
