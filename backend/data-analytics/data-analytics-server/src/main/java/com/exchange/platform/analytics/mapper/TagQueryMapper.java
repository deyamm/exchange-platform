package com.exchange.platform.analytics.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.*;
import com.exchange.platform.analytics.api.request.TagQueryRequest;

/**
 * 标签查询读模型：在 SQL 中完成来源合并、计数和分页。
 * 所有当前状态以 target_tag_effective 视图为准，不能直接信任来源行的历史状态。
 */
public interface TagQueryMapper {

    /**
     * 先按标签和完整标的身份汇总：任一来源有效则标签有效，否则待确认优先于失效。
     */
    String GROUPED = """
            SELECT
                tag_id,
                target_type,
                target_code,
                MAX(target_name_snapshot) target_name,
                CASE
                    WHEN SUM(effective_state='ACTIVE')>0 THEN 'ACTIVE'
                    WHEN SUM(effective_state='PENDING')>0 THEN 'PENDING'
                    ELSE 'INACTIVE'
                END state,
                SUM(effective_state='ACTIVE') active_count,
                SUM(effective_state='PENDING') pending_count,
                GROUP_CONCAT(
                    DISTINCT CASE WHEN effective_state &lt;&gt; 'INACTIVE' THEN source_type END
                    ORDER BY source_type
                ) source_types,
                MAX(updated_at) updated_at
            FROM target_tag_effective
            GROUP BY tag_id, target_type, target_code
            """;

    /**
     * 标签定义筛选；来源筛选描述已有规则关联或手工记录，不等同于当前命中。
     */
    String TAG_FILTER = """
            <where>
                <if test="q.keyword != null and q.keyword != ''">
                    AND (
                        d.tag_name LIKE CONCAT('%',#{q.keyword},'%')
                        OR d.tag_code LIKE CONCAT('%',#{q.keyword},'%')
                    )
                </if>
                <if test="q.targetType != null">
                    AND d.target_type=#{q.targetType,typeHandler=org.apache.ibatis.type.EnumTypeHandler}
                </if>
                <if test="q.category != null and q.category != ''">
                    AND d.category=#{q.category}
                </if>
                <if test="q.status != null">
                    AND d.status=#{q.status,typeHandler=org.apache.ibatis.type.EnumTypeHandler}
                </if>
                <if test="q.sourceType == 'RULE'">
                    AND EXISTS(SELECT 1 FROM tag_rule_binding b WHERE b.tag_id=d.id)
                </if>
                <if test="q.sourceType == 'MANUAL'">
                    AND EXISTS(
                        SELECT 1 FROM target_tag_source s
                        WHERE s.tag_id=d.id AND s.source_type='MANUAL'
                    )
                </if>
                <if test="q.sourceType == 'BOTH'">
                    AND EXISTS(SELECT 1 FROM tag_rule_binding b WHERE b.tag_id=d.id)
                    AND EXISTS(
                        SELECT 1 FROM target_tag_source s
                        WHERE s.tag_id=d.id AND s.source_type='MANUAL'
                    )
                </if>
            </where>
            """;

    /**
     * 统计符合管理筛选条件的标签定义数。
     */
    @Select("<script>SELECT COUNT(*) FROM tag_definition d " + TAG_FILTER + "</script>")
    long countTags(@Param("q") TagQueryRequest query);

    /**
     * 查询标签管理页，统计去重后的有效标的和待确认标的数量。
     */
    @Select("""
            <script>
            SELECT
                d.id,
                d.tag_code AS tagCode,
                d.tag_name AS tagName,
                d.target_type AS targetType,
                d.category, d.color, d.description, d.status,
                (SELECT COUNT(*) FROM tag_rule_binding b WHERE b.tag_id=d.id) AS ruleCount,
                COALESCE(c.active_count,0) AS activeTargetCount,
                COALESCE(c.pending_count,0) AS pendingTargetCount
            FROM tag_definition d
            LEFT JOIN (
                SELECT tag_id, SUM(state='ACTIVE') active_count, SUM(state='PENDING') pending_count
                FROM (
            """ + GROUPED + """
                ) g
                GROUP BY tag_id
            ) c ON c.tag_id=d.id
            """ + TAG_FILTER + " ORDER BY d.id DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<Map<String, Object>> tags(@Param("q") TagQueryRequest query, @Param("offset") long offset,
            @Param("limit") int limit);

    /**
     * 标签与标的两个查询入口共用的分页筛选条件。
     */
    String TARGET_FILTER = """
            <where>
                <if test="tagId != null">
                    AND g.tag_id=#{tagId}
                </if>
                <if test="q.targetType != null">
                    AND g.target_type=#{q.targetType,typeHandler=org.apache.ibatis.type.EnumTypeHandler}
                </if>
                <if test="q.targetCode != null and q.targetCode != ''">
                    AND g.target_code=#{q.targetCode}
                </if>
                <if test="q.state != null and q.state != ''">
                    AND g.state=#{q.state}
                </if>
            </where>
            """;

    /**
     * 按汇总后的标的计数，避免多个来源造成重复分页。
     */
    @Select("<script>SELECT COUNT(*) FROM (" + GROUPED + ") g " + TARGET_FILTER + "</script>")
    long countTargets(@Param("tagId") Long tagId, @Param("q") TagQueryRequest query);

    /**
     * 分页返回当前标签汇总及来源类型，不携带完整计算证据。
     */
    @Select("""
            <script>
            SELECT
                d.tag_code AS tagCode, d.tag_name AS tagName, d.color,
                g.target_type AS targetType, g.target_code AS targetCode, g.target_name AS targetName,
                g.state,
                g.active_count AS activeSourceCount, g.pending_count AS pendingSourceCount,
                g.source_types AS sourceTypes, g.updated_at AS updatedAt
            FROM (
            """
            + GROUPED + ") g JOIN tag_definition d ON d.id=g.tag_id " + TARGET_FILTER
            + " ORDER BY g.target_code,g.tag_id LIMIT #{limit} OFFSET #{offset}</script>")
    List<Map<String, Object>> targets(@Param("tagId") Long tagId, @Param("q") TagQueryRequest query,
            @Param("offset") long offset, @Param("limit") int limit);

    /**
     * 分页返回实际来源和未初始化候选来源，并补充业务审计信息。
     */
    @Select("""
            SELECT
                e.source_id AS id, e.source_type AS sourceType, e.effective_state AS state,
                r.rule_code AS ruleCode, r.rule_name AS ruleName,
                s.reason, s.last_truth AS lastTruth,
                s.last_known_truth AS lastKnownTruth, s.last_known_at AS lastKnownAt,
                s.feature_description AS featureDescription, s.judgement_basis AS judgementBasis,
                s.review_at AS reviewAt,
                s.created_by AS createdBy, s.updated_by AS updatedBy,
                s.created_at AS createdAt, s.updated_at AS updatedAt, s.evaluated_at AS evaluatedAt,
                s.window_start AS windowStart, s.window_end AS windowEnd,
                s.rule_config_version AS configVersion
            FROM target_tag_effective e
            LEFT JOIN target_tag_source s ON s.id=e.source_id
            LEFT JOIN alert_rule r ON r.id=e.rule_id
            WHERE e.tag_id=#{tagId} AND e.target_type=#{type} AND e.target_code=#{code}
            ORDER BY e.source_type,e.rule_id
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<Map<String, Object>> sources(@Param("tagId") Long tagId, @Param("type") String type,
            @Param("code") String code,
            @Param("offset") long offset, @Param("limit") int limit);

    /**
     * 统计单个标的的全部来源，包括尚未落库的自动候选。
     */
    @Select("SELECT COUNT(*) FROM target_tag_effective WHERE tag_id=#{tagId} AND target_type=#{type} AND target_code=#{code}")
    long countSources(@Param("tagId") Long tagId, @Param("type") String type, @Param("code") String code);

    /**
     * 查询标签已关联的规则及提醒输出开关。
     */
    @Select("""
            SELECT
                r.rule_code AS ruleCode, r.rule_name AS ruleName,
                r.config_version AS configVersion, r.status,
                r.notification_enabled AS notificationEnabled
            FROM tag_rule_binding b
            JOIN alert_rule r ON r.id=b.rule_id
            WHERE b.tag_id=#{tagId}
            ORDER BY r.id
            LIMIT #{limit} OFFSET #{offset}
            """)
    List<Map<String, Object>> rules(@Param("tagId") Long tagId, @Param("offset") long offset,
            @Param("limit") int limit);

    /**
     * 读取规则当前的标签输出配置。
     */
    @Select("SELECT tag_code FROM tag_definition d JOIN tag_rule_binding b ON b.tag_id=d.id WHERE b.rule_id=#{ruleId}")
    List<String> tagCodes(Long ruleId);

    /**
     * 为一页规则批量查询输出标签及当前自动来源统计。
     */
    @Select("""
            <script>
            SELECT
                b.rule_id AS ruleId, d.tag_code AS tagCode, d.tag_name AS tagName, d.status,
                (
                    SELECT COUNT(*) FROM target_tag_effective e
                    WHERE e.rule_id=b.rule_id AND e.tag_id=b.tag_id AND e.effective_state='ACTIVE'
                ) AS activeTargetCount,
                (
                    SELECT COUNT(*) FROM target_tag_effective e
                    WHERE e.rule_id=b.rule_id AND e.tag_id=b.tag_id AND e.effective_state='PENDING'
                ) AS pendingTargetCount
            FROM tag_rule_binding b
            JOIN tag_definition d ON d.id=b.tag_id
            WHERE b.rule_id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    List<Map<String, Object>> ruleOutputs(@Param("ids") List<Long> ids);
}
