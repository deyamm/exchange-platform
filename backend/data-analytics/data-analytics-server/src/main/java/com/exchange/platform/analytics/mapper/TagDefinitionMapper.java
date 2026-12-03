package com.exchange.platform.analytics.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.analytics.entity.TagDefinition;
import org.apache.ibatis.annotations.Select;

/**
 * 标签定义持久化接口，管理写入和计算领取共用标签行锁。
 */
public interface TagDefinitionMapper extends BaseMapper<TagDefinition> {

    /**
     * 锁定标签定义，串行化启停、手工写入和自动来源更新。
     */
    @Select("SELECT * FROM tag_definition WHERE id = #{id} FOR UPDATE")
    TagDefinition lock(Long id);
}
