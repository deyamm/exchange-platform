package com.exchange.platform.research.api.request;

import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import org.springframework.format.annotation.DateTimeFormat;

/** Bounded original-fact filters; time bounds apply to the selected record's recordedAt. */
@Getter
@Setter
public class StrategyRuntimeQuery {
    private String strategyId;
    private String version;
    private String instanceId;
    private String eventId;
    private String status;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime from;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime until;
    private int pageNo = 1;
    private int pageSize = 20;

    /** Uses long arithmetic even though the public page range is bounded. */
    public long getOffset() {
        return ((long) pageNo - 1) * pageSize;
    }
}
