# 任务 03-03 公共能力候选清单

核验日期：2026-12-15（Asia/Shanghai）。范围：M-08 查询管理、M-09 追溯管理。代码基线 `c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`。候选表示已观察到的复用价值，不代表已建成公共平台或本次要抽取新服务。

| 编号 | 候选及实际证据 | 已有消费者/依赖 | 复用限制 |
|---|---|---|---|
| C-01 | 数据集目录及详情读取：[DatasetController](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/controller/DatasetController.java#L54)、[DatasetServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java#L176) | 目录/详情页、分析域元数据绑定使用同一资产及版本标准 | 当前视图；字段结构取 Dataset 引用版本；不是历史资产快照。页面仅支持部分后端筛选，详情未展示 latestTaskRun/latestResultSummary |
| C-02 | 按 runId 的日志、异常、问题分页：[MonitorServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/MonitorServiceImpl.java#L65) | MonitorPage；getTrace 另行直接读同表，未复用分页方法 | 真实筛选只有 runId/createdAt；无处理状态、taskCode/logLevel 实际过滤；内容受上游归集缺失影响 |
| C-03 | 只读运行上下文聚合：[getTaskRunDetail](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L277)、[getTrace](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/MonitorServiceImpl.java#L142) | 执行详情已调用前者；后者前端声明存在路径差异 | Trace 缺 Dataset/规则版本/类型结构，缺快照保护不足；三类留痕全量读取；摘要不能保证唯一或最新 |
| C-04 | 执行配置证据及对象转换：[Snapshot 生成](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L517)、[ExecutionConverter](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/converter/ExecutionConverter.java#L45) | 执行请求、运行详情、Trace 共享冻结配置或 Converter | Snapshot 为字符串 JSON；不是独立公共快照服务；未冻结动态主数据展开值/处理器代码/规则内容；前后端版本属性名不一致 |
| C-05 | 受控 Dataset 标准行读取：[UnifiedDatasetRowReader](../../../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/masterdata/UnifiedDatasetRowReader.java#L33)、[DatasetReadService](../../../../data-server/app/service/analytics/dataset_read_service.py#L84) | 主数据适配器已使用；M-08 查询页尚未接入 | 邻接已有跨域能力，不归 M-08 独占。Java 提供物理绑定，Python 按 schema 选连接；返回行列表无 total，页长上限 2000，无 runId 切片，不允许页面任意提交物理表列 |
| C-06 | ApiResponse/PageResult、请求编号和统一解包：[PageResult](../../../../backend/common/common-core/src/main/java/com/exchange/platform/common/core/page/PageResult.java)、[http.ts](../../../../frontend/src/utils/http.ts) | 查询、追溯和其他业务接口 | 前端 any 不验证响应形状；统一封装不会修正 URL、字段、实际筛选逻辑或替代鉴权 |

以下不作为现成公共能力：`/monitor/results` 独立结果检索、任务运行概况聚合、规则版本历史、完整历史重放/差异比较、字段级血缘；当前没有相应完整实现证据。功能逐项证据见 [M-08 §3](M-08.md#3-实际实现情况)、[M-09 §3](M-09.md#3-实际实现情况)。

数据所有权仍归生产模块：M-01 模板版本、M-03 类型版本、M-05 快照、M-07 运行结果/资产/留痕；M-08/M-09 消费这些对象，不通过读取接口维护执行状态。复用前须核验当前代码及消费者契约，不能只依据 GitNexus 调用边或接口注释。
