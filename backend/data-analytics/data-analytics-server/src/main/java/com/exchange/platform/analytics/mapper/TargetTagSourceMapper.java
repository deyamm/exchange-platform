package com.exchange.platform.analytics.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.analytics.entity.TargetTagSource;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 按来源保存标签判断和计算租约，手工来源与各规则来源相互独立。
 */
public interface TargetTagSourceMapper extends BaseMapper<TargetTagSource> {

    /**
     * 锁定单个来源，用于租约领取和结果提交的最终校验。
     */
    @Select("SELECT * FROM target_tag_source WHERE id = #{id} FOR UPDATE")
    TargetTagSource lock(Long id);

    /**
     * 显式将租约字段写为 NULL，避免通用更新策略忽略空值。
     */
    @Update("UPDATE target_tag_source SET lease_token=NULL,lease_until=NULL WHERE id=#{id}")
    void clearLease(Long id);
}
