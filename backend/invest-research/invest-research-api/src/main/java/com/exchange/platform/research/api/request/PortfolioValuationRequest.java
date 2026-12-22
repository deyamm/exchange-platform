package com.exchange.platform.research.api.request;

import java.time.LocalDate;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;

/** 补算只给截止日；修订另提供原快照身份和原因，不接受行情或物理绑定。 */
public record PortfolioValuationRequest(@NotNull LocalDate throughDate,
        String revisesSnapshotId, @Size(max = 500) String reason) { }
