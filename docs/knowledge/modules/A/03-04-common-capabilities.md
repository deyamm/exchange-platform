# 03-04 公共能力候选清单

核验日期：2026-12-16（Asia/Shanghai）；代码/索引基线同 A-01～A-06。候选仅指现有能力可复用，不建议在本任务中抽取、重构或新增服务。

| 候选 | 现有能力与调用方 | 数据归属/契约 | 复用限制与证据 |
|---|---|---|---|
| C-01 标的身份与范围 | MarketTargetService，规则/标签/筛选/排行/对比使用 | 发布主数据归主数据域；type+code 是身份 | WATCH_GROUP 直接读关注行，不重验发布状态，不恢复历史成员；不能笼统宣称所有范围均经过发布校验。[MT][RB][TSM] |
| C-02 指标来源读取 | CollectionDatasetMetadataClient，指标配置和执行使用 | Dataset/类型版本/标准字段归采集域；analytics 存稳定编码 | 配置视图不含物理映射，执行视图受控返回映射；当前版本派生，不保证来源冻结。失败转换 BusinessException。[CM] |
| C-03 单位、类型和时间能力 | MetricUnitPolicy、MetricAggregationPolicy、MetricCapabilityResolver | Java 策略输出 capabilities；Python 按输入倍率执行 | 单位为协议编码，不能输入 `%` 等旧展示符号代替；非数值/不支持周期需拒绝，配置资产类型不代表计算类型。[UP][AP][MC][PYM] |
| C-04 统一表达式/条件分析 | MetricAnalysisService → DataServiceClient → Python MetricAnalysisService/Evaluator | Map JSON，schemaVersion=2、planHash/执行身份/计算版本；Decimal 字符串 | 分批 200，限股票/指数、单 Dataset 查询；输出完整性需验证；不复用为业务结果事务。实际实现自带 Dataset SQL reader，不误写为调用 DatasetReadService。[MAE][MAP][DC][PYR][PYS][PYE] |
| C-05 计算后版本复核与通知幂等 | AlertEvaluationWriter，规则/提醒使用 | Java 独立提交事务；rule/binding/version/dataTime/fingerprint 唯一消息身份 | 不是通用无条件写库接口；远程成功不代表提交；消息水位不支持同水位再次通知，标签可同周期更新。[RW][RSQL] |
| C-06 标签来源与租约 | TagService、TagEvaluationWriter，手工及规则来源 | 标签归 analytics；sourceKey 区分 MANUAL 与规则；激活/关联/修订/租约身份 | 单规则最多一个标签；手工来源共享，不是用户隔离；来源说明和最近证据不构成完整审计历史。[TSM][TSO][TW][TWC] |
| C-07 标签有效状态读模型 | target_tag_effective + TagQueryMapper | 在数据库按 tag/type/code 聚合 | ACTIVE 优先于 PENDING；来源行历史 state 不等于当前有效状态；未初始化候选也计待确认。[TVIEW][TQ] |
| C-08 前端选择/证据组件 | MetricSelector、MetricExpressionEditor、MetricConditionEditor、AnalysisEvidence、AddTargetFormDialog | 业务表达式/稳定编码和后端证据 | 不负责来源最终校验；关注组字段转换仍有问题；场景/视图未有证据可作为通用动态页面平台。[AF][RF][AD][WF][VF] |

配置主档（场景/组/指标/视图）没有统一的配置版本管理；不要把 A-05 configVersion、A-06 activationVersion、采集 DataTypeVersion 和执行 calculationVersion 混成同一版本体系。[V1][RSQL][TSQL][PYM]

验证范围与未解决问题见[遗留问题和测试记录](03-04-issues.md)。其中集成/浏览器存在失败，以上复用点均保留各自测试边界。

[MT]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MarketTargetService.java#L75
[RB]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertRuleServiceImpl.java#L271
[TSM]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/TagService.java#L135
[CM]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/client/CollectionDatasetMetadataClient.java#L35
[UP]: ../../../../backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/support/MetricUnitPolicy.java#L6
[AP]: ../../../../backend/data-analytics/data-analytics-api/src/main/java/com/exchange/platform/analytics/api/support/MetricAggregationPolicy.java#L8
[MC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricCapabilityResolver.java#L22
[PYM]: ../../../../data-server/app/schemas/analytics/metric_analysis.py#L140
[MAE]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java#L315
[MAP]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java#L467
[DC]: ../../../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java#L40
[PYR]: ../../../../data-server/app/api/v1/metric_analysis_api.py#L12
[PYS]: ../../../../data-server/app/service/analytics/metric_analysis_service.py#L150
[PYE]: ../../../../data-server/app/service/analytics/expression_evaluator.py#L37
[RW]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AlertEvaluationWriter.java#L77
[RSQL]: ../../../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V3__create_alert_message.sql#L1
[TSO]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/TagService.java#L256
[TW]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/TagEvaluationWriter.java#L71
[TWC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/TagEvaluationWriter.java#L132
[TVIEW]: ../../../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V6__target_tags.sql#L77
[TQ]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/mapper/TagQueryMapper.java#L17
[AF]: ../../../../frontend/src/views/appconfig/appmetric/AppMetricFormDialog.vue#L1
[RF]: ../../../../frontend/src/views/appconfig/alertrule/AlertRuleEditorDialog.vue#L1
[AD]: ../../../../frontend/src/components/common/AddTargetFormDialog.vue#L129
[WF]: ../../../../frontend/src/views/appconfig/watchtarget/WatchTargetFormDialog.vue#L142
[VF]: ../../../../frontend/src/views/appconfig/viewconfig/ViewConfigFormDialog.vue#L109
[V1]: ../../../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V1__application_config_management.sql#L1
[TSQL]: ../../../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V6__target_tags.sql#L2
