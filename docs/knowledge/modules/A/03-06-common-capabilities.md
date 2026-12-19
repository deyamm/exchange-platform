# 任务 03-06 公共能力候选清单

核验日期：2026-12-16（Asia/Shanghai）；代码基线 master / `c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。本清单只识别已有能力，不要求本次抽取、重构或扩展服务。业务模块见 [A-13](A-13.md)、[A-14](A-14.md)、[A-15](A-15.md)，运行结果与遗留问题见[核验记录](03-06-issues.md)。

| 编号 | 候选能力/当前提供者 | 已有消费者 | 复用契约与限制 | 证据 |
|---|---|---|---|---|
| C-01 | 冻结执行上下文；AnalysisExecutionContextFactory | 筛选、排行、对比及回看 | request、展示名/单位/表达式、resolvedScope 与原结果成对使用；不是历史范围版本服务 | [CTX] |
| C-02 | 完整执行缓存与分页；AnalysisResultCache | 三类分析及保存 | 类型+queryId、默认 TTL 1800 秒、页长≤200、有效空结果保留 meta；没有用户维度，不能当永久存储 | [CACHE] |
| C-03 | V2 快照及最近摘要；AnalysisSnapshotStore / AppResultMapper | 三类分析和历史抽屉 | 单行 JSON、确定性 ID 去重、按执行时间取最近十条；只认 V2，持久分页需读全量 JSON | [SS] [SR] [REC] |
| C-04 | 精确十进制 JSON；AnalysisParameterCodec | 快照与数据库回读 | BigDecimal 专用包装与还原必须成对；不要直接把数据库包装结构暴露为其他业务协议 | [CODEC] |
| C-05 | 执行状态与抽屉；useAnalysisExecution / AnalysisExecutionControls | 三个分析页 | 草稿/提交分开、请求序号、失败保留、按类型历史；仅支持 V2 上下文，不保证任意页面自动隔离 | [LIFE] [UI] |
| C-06 | 标签当前状态与独立来源；TagService / target_tag_effective | 标签管理和规则页来源查询；另有反向标的 API | 完整标的身份、三态、版本/绑定/新鲜度联查；来源历史 state 不得替代有效视图，非完整历史日志 | [TS] [TE] [SQL6] [TQ] |
| C-07 | 最近提醒及卡片；AlertMessageServiceImpl / RecentAlertMessages | 股票、指数详情 | limit 1～50，原消息证据及名称快照；不是全量消息中心，切换请求隔离尚待验证 | [MS] [MESSAGES] [CARD] |
| C-08 | 同次计算证据；Python Evaluator / AnalysisEvidence | 分析、提醒、标签 | metadata 与输入/条件结果引用配对；FULL/AUTO 才有完整输入序列，不取最新值、不代表完整采集链 | [PE] [EUI] |
| C-09 | 详情来源元信息；build_meta | 股票/指数详情及各明细 | 只提供固定三库概述、日期、生成时刻和缺失警告；dataVersion 不是发布版本，不宜直接提升为通用血缘服务 | [PMETA] [PSTOCK] [PINDEX] |

数据归属保持现状：应用服务拥有快照、消息与标签来源；采集域拥有 Dataset 定义与物理映射；Python 负责受控读取及计算，浏览器负责展示。模块间复用应沿现有接口，不直接跨域改写来源数据。[SS] [TAGSQL] [PLAN] [PS]

[CTX]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisExecutionContextFactory.java#L23

[CACHE]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisResultCache.java#L30

[SS]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisSnapshotStore.java#L36

[SR]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisSnapshotStore.java#L76

[REC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/mapper/AppResultMapper.java#L12

[CODEC]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisParameterCodec.java#L22

[LIFE]: ../../../../frontend/src/utils/useAnalysisExecution.ts#L24

[UI]: ../../../../frontend/src/components/common/AnalysisExecutionControls.vue#L1

[TS]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/TagService.java#L194

[TE]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/TagService.java#L223

[SQL6]: ../../../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V6__target_tags.sql#L77

[TQ]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/mapper/TagQueryMapper.java#L17

[MS]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertMessageServiceImpl.java#L164

[MESSAGES]: ../../../../frontend/src/components/common/RecentAlertMessages.vue#L23

[CARD]: ../../../../frontend/src/components/common/AlertMessageCard.vue#L1

[PE]: ../../../../data-server/app/service/analytics/expression_evaluator.py#L22

[EUI]: ../../../../frontend/src/components/common/AnalysisEvidence.vue#L1

[PMETA]: ../../../../data-server/app/utils/target_detail_utils.py#L414

[PSTOCK]: ../../../../data-server/app/service/analytics/stock_service.py#L79

[PINDEX]: ../../../../data-server/app/service/analytics/index_service.py#L138

[TAGSQL]: ../../../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V6__target_tags.sql#L32

[PLAN]: ../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java#L342

[PS]: ../../../../data-server/app/service/analytics/metric_analysis_service.py#L150
