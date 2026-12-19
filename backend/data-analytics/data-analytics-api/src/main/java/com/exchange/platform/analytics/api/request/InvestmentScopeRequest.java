package com.exchange.platform.analytics.api.request;

import java.util.List;
import javax.validation.Valid;
import javax.validation.constraints.*;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/** 投资当前候选范围；仅引用逻辑身份，不接受物理数据绑定或客户端成员快照。 */
public final class InvestmentScopeRequest {
    @NotNull
    @Size(max = 50)
    @JsonProperty("sources")
    private final List<@NotNull @Valid InvestmentScopeSource> sources;

    @NotNull
    @Size(max = 1000)
    @JsonProperty("excludedCodes")
    private final List<@NotBlank @Size(max = 64) String> excludedCodes;

    /** 显式构造不可变引用对象；使用普通类确保旧Jackson嵌套未知字段校验生效。 */
    @JsonCreator
    public InvestmentScopeRequest(@JsonProperty("sources") List<InvestmentScopeSource> sources,
            @JsonProperty("excludedCodes") List<String> excludedCodes) {
        this.sources = sources;
        this.excludedCodes = excludedCodes;
    }

    /** 返回逻辑来源定义，名称与原范围协议一致。 */
    public List<InvestmentScopeSource> sources() {
        return sources;
    }

    /** 返回显式排除的完整股票身份。 */
    public List<String> excludedCodes() {
        return excludedCodes;
    }

    /** 拒绝后续阶段条件等未知字段，避免旧Jackson在嵌套record上静默忽略。 */
    @JsonAnySetter
    public void rejectUnknown(String name, Object value) {
        throw new IllegalArgumentException("不支持的范围字段：" + name);
    }

}
