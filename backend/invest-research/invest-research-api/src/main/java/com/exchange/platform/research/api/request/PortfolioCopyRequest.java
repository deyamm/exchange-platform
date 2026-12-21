package com.exchange.platform.research.api.request;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Pattern;
import javax.validation.constraints.Positive;
import javax.validation.constraints.Size;

/** 复制使用新编码、名称以及源主档版本。 */
public record PortfolioCopyRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String code,
        @NotBlank @Size(max = 100) String name,
        @NotNull @Positive Long version) {
}
