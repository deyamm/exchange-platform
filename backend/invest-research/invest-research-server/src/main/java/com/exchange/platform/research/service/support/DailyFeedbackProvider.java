package com.exchange.platform.research.service.support;

import com.exchange.platform.research.mapper.AccountExecutionMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

/** Same H original result protocol, with exact daily binding attempt scope. */
@Component
public class DailyFeedbackProvider extends HistoricalFeedbackProvider {
    public DailyFeedbackProvider(AccountExecutionMapper executions, ObjectMapper json, AccountFeedbackReader originals) {
        super(executions, json, originals);
    }

    @Override
    public String environment() {
        return "DAILY_ACCOUNT";
    }
}
