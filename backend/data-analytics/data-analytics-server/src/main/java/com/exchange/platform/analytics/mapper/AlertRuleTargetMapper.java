package com.exchange.platform.analytics.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Select;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.analytics.entity.AlertRuleTarget;

public interface AlertRuleTargetMapper extends BaseMapper<AlertRuleTarget> {
    @Select("SELECT * FROM alert_rule_target WHERE id = #{id} FOR UPDATE")
    AlertRuleTarget selectForUpdate(Long id);

    @Select("SELECT * FROM alert_rule_target WHERE rule_id = #{ruleId} AND id > #{afterId} ORDER BY id LIMIT #{limit}")
    List<AlertRuleTarget> selectBatch(Long ruleId, Long afterId, int limit);
}
