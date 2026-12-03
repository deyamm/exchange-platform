package com.exchange.platform.analytics.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.analytics.entity.TagRuleBinding;
import org.apache.ibatis.annotations.Select;

/**
 * 规则与输出标签的关联持久化接口；唯一约束限制一条规则最多一个标签。
 */
public interface TagRuleBindingMapper extends BaseMapper<TagRuleBinding> {

    /**
     * 在需要修改关联时取得行锁，调用方先持有规则和标签锁。
     */
    @Select("SELECT * FROM tag_rule_binding WHERE id = #{id} FOR UPDATE")
    TagRuleBinding lock(Long id);
}
