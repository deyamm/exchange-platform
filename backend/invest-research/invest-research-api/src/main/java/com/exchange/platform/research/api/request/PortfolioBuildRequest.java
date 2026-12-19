package com.exchange.platform.research.api.request;

import java.math.BigDecimal;
import java.util.List;
import javax.validation.Valid;
import javax.validation.constraints.*;

/** 手工构建只接收选择及依据，可信范围、约束和行业不由浏览器提供。 */
public record PortfolioBuildRequest(
        @NotNull @Min(1) Long allocationRevision,
        @NotNull @Pattern(regexp = "ABSOLUTE|RELATIVE|EQUAL") String mode,
        @NotNull @DecimalMin("0") @DecimalMax("1") @Digits(integer = 1, fraction = 8) BigDecimal exposure,
        @NotNull @Size(max = 100000) List<@NotNull @Valid Selection> selected) {

    /** 拒绝后续阶段字段和调用方注入的范围、行业、结果。 */
    @com.fasterxml.jackson.annotation.JsonAnySetter
    public void rejectUnknown(String name, Object value) {
        throw new IllegalArgumentException("不支持的构建字段：" + name);
    }

    /** basis在固定绝对/相对模式由纯内核校验；等权无需依据。 */
    public record Selection(
            @NotNull @Pattern(regexp = "STOCK") String targetType,
            @NotNull @Pattern(regexp = "^[A-Z0-9]+\\.[A-Z0-9]+$") @Size(max = 64) String code,
            @DecimalMin("0") @Digits(integer = 20, fraction = 18) BigDecimal basis) {

        /** 不允许客户端提供实际行业或其他未支持属性。 */
        @com.fasterxml.jackson.annotation.JsonAnySetter
        public void rejectUnknown(String name, Object value) {
            throw new IllegalArgumentException("不支持的选择字段：" + name);
        }
    }
}
