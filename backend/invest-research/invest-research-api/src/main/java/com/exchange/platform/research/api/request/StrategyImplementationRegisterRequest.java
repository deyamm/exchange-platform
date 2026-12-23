package com.exchange.platform.research.api.request;

import javax.validation.constraints.NotNull;
import javax.validation.constraints.Pattern;

/** 登记只接收固定身份；未知字段由S控制器额外拒绝。 */
public record StrategyImplementationRegisterRequest(
        @NotNull @Pattern(regexp = "[a-z][a-z0-9-]{0,63}") String implementationCode,
        @NotNull @Pattern(regexp = "[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}") String version) {
}
