package com.exchange.platform.research.service;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.request.StrategySaveRequest;
import com.exchange.platform.research.api.response.StrategyView;

/** Strategy identity, raw draft, status and filtered query operations. */
public interface StrategyIdentityService {
    /** Creates a stable identity and its first revision-zero draft. */
    StrategyView create(StrategySaveRequest request);
    /** Updates identity and raw draft if the expected revision is current. */
    StrategyView update(String id, StrategySaveRequest request);
    /** Trusted historical restoration may restore the original construction mode. */
    StrategyView restoreDraft(String id, StrategySaveRequest request);
    /** Creates a new identity and independent copy of a source draft. */
    StrategyView copy(String id, String code, String name);
    /** Retains all draft data while changing active status. */
    StrategyView setActive(String id, boolean active);
    /** Reads an original identity and raw draft without reinitializing defaults. */
    StrategyView get(String id);
    /** Returns a bounded strategy catalog filtered by status and keyword. */
    PageResult<StrategyView> list(String keyword, String status, String mode, String styleTag, String methodTag,
        int pageNo, int pageSize);
}
