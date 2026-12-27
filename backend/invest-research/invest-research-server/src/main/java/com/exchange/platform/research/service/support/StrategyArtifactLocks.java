package com.exchange.platform.research.service.support;

import java.sql.SQLException;
import java.util.function.Supplier;
import org.springframework.dao.DataAccessException;
import com.exchange.platform.common.core.exception.BusinessException;

/** Converts MySQL NOWAIT contention under the S gate into a bounded, retryable business refusal. */
public final class StrategyArtifactLocks {
    private StrategyArtifactLocks() {}

    /** The enclosing transaction must roll back; unrelated SQL errors retain their original cause. */
    public static <T> T available(Supplier<T> lockingRead) {
        return available(lockingRead, "HISTORICAL_STATE_BUSY：历史状态正在处理，请稍后重试");
    }

    /** Each owner supplies its existing diagnostic while sharing the same exact NOWAIT detection. */
    public static <T> T available(Supplier<T> lockingRead, String busyMessage) {
        try {
            return lockingRead.get();
        } catch (DataAccessException failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof SQLException sql && sql.getErrorCode() == 3572) {
                    throw new BusinessException(40901, busyMessage);
                }
            }
            throw failure;
        }
    }
}
