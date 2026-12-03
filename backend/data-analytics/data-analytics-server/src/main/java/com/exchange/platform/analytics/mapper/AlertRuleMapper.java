package com.exchange.platform.analytics.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.analytics.api.request.AlertRuleQueryRequest;
import com.exchange.platform.analytics.entity.AlertRule;

/**
 * 共享规则持久化与分页查询接口；输出筛选在数据库分页之前执行。
 */
public interface AlertRuleMapper extends BaseMapper<AlertRule> {
    String FILTERS = """
            FROM alert_rule r LEFT JOIN app_metric m ON m.metric_code = r.metric_code
            <where>
                <if test="q.outputMode == 'NOTICE'">AND r.notification_enabled=1</if>
                <if test="q.outputMode == 'TAG'">AND EXISTS(SELECT 1 FROM tag_rule_binding b WHERE b.rule_id=r.id)</if>
                <if test="q.outputMode == 'BOTH'">AND r.notification_enabled=1 AND EXISTS(SELECT 1 FROM tag_rule_binding b WHERE b.rule_id=r.id)</if>
                <if test="q.keyword != null and q.keyword != ''">AND (r.rule_code LIKE CONCAT('%',#{q.keyword},'%') OR r.rule_name LIKE CONCAT('%',#{q.keyword},'%'))</if>
                <if test="q.ruleName != null and q.ruleName != ''">AND r.rule_name LIKE CONCAT('%',#{q.ruleName},'%')</if>
                <if test="q.ruleCode != null and q.ruleCode != ''">AND r.rule_code = #{q.ruleCode}</if>
                <if test="q.ruleType != null">AND r.rule_type = #{q.ruleType}</if>
                <if test="q.groupCode != null and q.groupCode != ''">AND r.group_code = #{q.groupCode}</if>
                <if test="q.metricCode != null and q.metricCode != ''">AND r.metric_code = #{q.metricCode}</if>
                <if test="q.status != null">AND r.status = #{q.status}</if>
                <if test="q.targetType != null">AND m.target_type = #{q.targetType,typeHandler=org.apache.ibatis.type.EnumTypeHandler}</if>
                <if test="q.metricCategory != null and q.metricCategory != ''">AND m.metric_category = #{q.metricCategory}</if>
                <if test="q.targetCode != null and q.targetCode != ''">AND EXISTS (SELECT 1 FROM alert_rule_target t WHERE t.rule_id = r.id AND t.target_type = #{q.targetType,typeHandler=org.apache.ibatis.type.EnumTypeHandler} AND t.target_code = #{q.targetCode})</if>
                <if test="q.selectable">AND r.rule_type = 1 AND r.status = 1 AND m.status = 1 AND m.target_type IN ('STOCK','INDEX')</if>
            </where>
            """;
    @Select("<script>SELECT COUNT(*) " + FILTERS + "</script>")
    long countDefinitions(@Param("q") AlertRuleQueryRequest query);

    @Select("""
            <script>SELECT r.*, m.target_type AS inherited_target_type, m.metric_name, m.metric_category, m.unit,
            (m.status = 1 AND m.target_type IN ('STOCK','INDEX')) AS metric_available,
            (SELECT COUNT(*) FROM alert_rule_target t WHERE t.rule_id = r.id) AS target_count,
            EXISTS(SELECT 1 FROM alert_rule_target t WHERE t.rule_id = r.id AND t.target_type = #{q.targetType,typeHandler=org.apache.ibatis.type.EnumTypeHandler} AND t.target_code = #{q.bindingTargetCode}) AS bound_to_target
            """
            + FILTERS + " ORDER BY r.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<AlertRule> selectDefinitions(@Param("q") AlertRuleQueryRequest query, @Param("offset") long offset,
            @Param("limit") int limit);

    @Select("SELECT * FROM alert_rule WHERE rule_code = #{ruleCode} FOR UPDATE")
    AlertRule selectByCodeForUpdate(String ruleCode);

    @Select("SELECT * FROM alert_rule WHERE id = #{id} FOR UPDATE")
    AlertRule selectForUpdate(Long id);
}
