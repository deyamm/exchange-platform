package com.exchange.platform.analytics.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 标签对具体标的的一项贡献，独立记录手工判断或单条规则的当前结论与依据。
 */
@Data
@Accessors(chain = true)
@TableName("target_tag_source")
public class TargetTagSource {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tagId;
    private String targetType;
    private String targetCode;
    private String targetNameSnapshot;
    private String sourceType;

    /**
     * 手工来源固定为 MANUAL；规则来源为 RULE:规则ID，参与来源唯一约束。
     */
    private String sourceKey;
    private Long ruleId;

    /**
     * 本次计算对应的标签关联身份，解除并重建关联后旧结果失效。
     */
    private Long ruleTagBindingId;

    /**
     * 本次计算对应的候选标的绑定身份，防止同编码重新绑定时接受旧结果。
     */
    private Long ruleTargetBindingId;
    private Long ruleConfigVersion;
    private Long tagActivationVersion;

    /**
     * 来源最后保存的状态；对外展示还需校验规则、关联、版本和新鲜度。
     */
    private String state;
    private String reason;
    private String lastTruth;

    /**
     * 最近一次确定结论，未知结果不会覆盖它，供待确认状态说明使用。
     */
    private String lastKnownTruth;
    private LocalDateTime lastKnownAt;

    /**
     * 针对当前标的的手工特征描述，允许显式清空，与标签公共说明分开。
     */
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String featureDescription;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private String judgementBasis;

    /**
     * 手工复核日期，仅作复核参考，到期不会自动撤销标签。
     */
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private LocalDateTime reviewAt;
    private String conditionSnapshotJson;

    /**
     * 同时保存最近尝试与最近确定结论的计算证据。
     */
    private String evidenceJson;
    private String inputFingerprint;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private LocalDateTime effectiveAsOfTime;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private LocalDateTime windowStart;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private LocalDateTime windowEnd;
    private LocalDateTime lastAttemptAt;
    private LocalDateTime evaluatedAt;

    /**
     * 自动来源的新鲜度截止时间，到期后读模型显示为待确认。
     */
    private LocalDateTime nextRefreshAt;

    /**
     * 本系统执行世代，配合租约令牌防止迟到任务覆盖后续结果。
     */
    private Long evaluationRevision;
    private String leaseToken;
    private LocalDateTime leaseUntil;
    private String createdBy;
    private String updatedBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
