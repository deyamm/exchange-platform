# 任务 03-01 公共能力候选清单

核验日期：2026-12-15（Asia/Shanghai）  
基线：`master@c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`  
范围：[M-01](M-01.md)、[M-02](M-02.md)、[M-03](M-03.md)、[M-04](M-04.md)。本表是已有能力及复用候选，不是新增开发计划；未进行抽取、重构或业务修复。

| 编号 | 能力、归属 | 已有使用方/契约 | 复用限制及证据 |
|---|---|---|---|
| C-01 | 任务能力注册与目录；Python / M-01 | Registry 注册模板和 handler；Java 拉当前模板数组 | 内存当前态；taskCode/handlerName 分别作键，可覆盖；版本号不选择历史源码。[registry.py](../../../../data-server/app/core/registry.py)、[collection_api.py](../../../../data-server/app/api/v1/collection/collection_api.py) |
| C-02 | 模板字段变更识别；M-01 | outputFields JSON 的 Java MD5 生成模板版本 | 仅比最新版本，数组顺序/描述等亦参与；同哈希可改写其他业务信息，无并发序列保证，不是通用不可变版本服务。[CollectionTaskServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java#L705) |
| C-03 | 业务主题目录；M-02 | M-01 树选择、主题前缀任务查询，Dataset/快照用编码归属 | 树查询与任务前缀归集机制不同；缺引用保护/历史名称版本，不适合直接承诺通用安全目录管理。[DataTopicServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DataTopicServiceImpl.java)、[任务查询](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java#L96) |
| C-04 | 逻辑字段集合与发布快照；M-03 | M-01 类型/列配置，DatasetService 结构和执行绑定 | fields 保存是完整集合替换；发布读已保存字段，类型删除会清版本；配置/映射未全面绑定发布快照。[DataTypeServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DataTypeServiceImpl.java#L251)、[DatasetServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java) |
| C-05 | 三段字段映射；M-01 | 来源字段→类型字段→物理列，执行 columns 下发 Python | 主档不带内容版本；UI 使用当前字段；现有表按 schema/table 找首条映射，不能视为多源唯一定位；约束多在 UI。[TaskConfigPage.vue](../../../../frontend/src/views/collectionconfig/collectiontask/TaskConfigPage.vue)、[CollectionTaskServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java#L401) |
| C-06 | 目标表创建/结构比对；数据源管理，M-01 复用 | 确认存储映射时调用 createTableIfMissing | 会执行外部 DDL；已有表仅检查请求列和类型，不验证所有约束或执行字段迁移；非跨库原子事务。[DataSourceServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DataSourceServiceImpl.java#L258) |
| C-07 | 字段标准化与精度转换；Python 流水线 | 两层 normalize，解析日期、Decimal、逻辑与物理类型 | 无映射报错；必填/唯一键空值排除；批内重复保留；未知类型透传；空值不自动填默认值。[normalize.py](../../../../data-server/app/tasks/pipeline/normalize.py) |
| C-08 | 基础行级校验；Python，M-04 候选 | clean_rows 的 NOT_NULL/GT_ZERO/NON_NEGATIVE，返回有效行/问题 | 无规则持久化/发布；Java 规则码未接到 cleaningRules；未知规则跳过、需已标准化输入。[clean.py](../../../../data-server/app/tasks/pipeline/clean.py)、[BaseCollectTask.clean](../../../../data-server/app/tasks/pipeline/base_collector.py#L202) |
| C-09 | 受限物理写入；Python 流水线 | schema 白名单、参数化数据值、APPEND/UPSERT | 按 schema 选 engine，非 dataSourceCode 直接决定连接；无唯一键为插入；OVERWRITE 不完整支持；唯一性依赖数据库实际索引。[writer.py](../../../../data-server/app/tasks/pipeline/writer.py) |
| C-10 | 执行配置快照；执行控制，消费 M-01～03 | TaskConfig/映射/列/参数固定到 runId；显式记录模板/类型版本号 | 不生成规则版本内容；不保存模板完整内容；handler 是当前代码；不能充当所有元数据的变更历史。[ExecutionServiceImpl](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L474) |
| C-11 | Web 请求/错误/分页基础设施；平台公共层 | M-01～03 前端 API 使用 http.ts，Java ApiResponse + PageResult | 前端收到的是解包 data，Python 模板 API 直接数组；X-Request-Id 是追踪字段，不能据存在此字段宣称配置写入幂等。[http.ts](../../../../frontend/src/utils/http.ts)、[DataTopicController](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/controller/DataTopicController.java) |

尚不能列为已具备的公共能力：引用安全删除、统一不可变版本管理、自动语义字段匹配、规则定义/版本仓库、规则表达式引擎、跨库分布式事务、历史 Python 代码重放。

验证证据与遗漏见[遗留问题和验证记录](03-01-issues.md)。C-04 有相邻下游测试，C-07/C-08 有本次隔离探针，其余多为源码核验，未完成真实数据库/HTTP 验收。

