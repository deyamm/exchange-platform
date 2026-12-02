package com.exchange.platform.analytics.mapper;

import org.apache.ibatis.annotations.Select;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.analytics.entity.AlertRuleRuntime;

public interface AlertRuleRuntimeMapper extends BaseMapper<AlertRuleRuntime> {
    @Select("SELECT * FROM alert_rule_runtime WHERE binding_id = #{bindingId} FOR UPDATE")
    AlertRuleRuntime selectForUpdate(Long bindingId);
}
