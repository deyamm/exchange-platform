# 任务 03-01 遗留问题及验证记录

核验日期：2026-12-15（Asia/Shanghai）  
核验提交：`c2b3c62e80eda157b1694cbae0e4a5e77fef7f19`（master）  
范围：概要设计的 M-01～M-04。仅新增知识文档，未修复下列问题；“待运行验证”与“静态确认存在缺口”分开记录。

模块：[M-01](M-01.md) · [M-02](M-02.md) · [M-03](M-03.md) · [M-04](M-04.md)；配套：[公共能力候选清单](03-01-common-capabilities.md)。

## 遗留问题清单

| 编号 | 模块/性质 | 证据及现状 | 对后续复用的影响/尚需核验 |
|---|---|---|---|
| Q-01 | M-01 版本差距，静态确认 | [doUpsertTaskTemplate](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java#L705)：输出字段哈希不变时改写最新版本其他业务字段 | 历史同号版本不保证不可变；需明确设计 §5.3.1 的快照边界，不能按版本号承诺完整重放 |
| Q-02 | M-01 删除约束，静态确认 | [deleteTaskTemplate](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java#L170) 不检查 FAILED，级联删除配置/映射而保留版本；版本列表却 require 主档存在 | 前端限制不是 API 保护；历史配置/映射和版本可访问性需另核验，不能直接删除有执行历史模板 |
| Q-03 | M-01～03 引用/状态校验不足，静态确认 | [saveTaskConfig](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java#L212) 只确认任务/模板版本；[主题删除](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DataTopicServiceImpl.java#L141)、[类型删除](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DataTypeServiceImpl.java#L198) 不查下游引用，后者还删全部版本 | 悬空主题/类型版本/映射引用有可能；真实存量和运行异常尚未验证。状态可从保存请求传入，不能只依赖专门启用/确认接口约束 |
| Q-04 | M-04 管理与下发缺失，静态确认 | [ruleCodesJson 保存](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java#L253)、[执行快照](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java#L517) 未转换规则内容；[Python clean](../../../../data-server/app/tasks/pipeline/base_collector.py#L202) 读取另一键 cleaningRules | 输入规则码不表示清洗生效。当前无已找到的规则实体、版本发布、类型绑定和引用查询链路；不能将提醒规则代替清洗规则 |
| Q-05 | M-02 目录约束，静态确认/环境待验证 | [saveDataTopic](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DataTopicServiceImpl.java#L75) 必须已有非空父编码，未校验循环/自指/层级；[前端表单](../../../../frontend/src/views/collectionconfig/datatopic/DataTopicFormDialog.vue) 用 ROOT 特殊编码和兄弟列表推新码 | 未核验运行库 ROOT 是否存在；改父时旧父叶子状态未回算，并发编号有唯一键冲突风险 |
| Q-06 | M-01/02 目录任务口径，静态确认 | [任务查询](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java#L96) 按 TaskTemplate 冗余主题前缀查，展示取 updatedAt 最新配置；[TaskPage.loadTable](../../../../frontend/src/views/collectionconfig/collectiontask/TaskPage.vue#L260) 未传 UI 上的配置状态/启停筛选 | 前缀不等于真实子树；多配置时列表归属可能与冗余筛选不一致；删除配置清空冗余归属的 null 更新是否生效依赖 MyBatis 字段更新策略，待运行核验 |
| Q-07 | M-03 类型目录及删除，静态确认 | [saveDataType](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DataTypeServiceImpl.java#L135) 不确认父存在或为类别；只检查本次具体节点叶子标志；字段维护/发布也只检查类型存在 | 允许通过直接接口破坏具体叶子约束；缺类型树关联任务展示。不能作为通用有引用保护的分类服务 |
| Q-08 | M-03 发布顺序/版本，静态确认，交互待验证 | [页面 handlePublish](../../../../frontend/src/views/collectionconfig/datatype/DataTypePage.vue#L374) 不先保存字段；[服务发布](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DataTypeServiceImpl.java#L307) 读数据库字段，客户端传 version；[字段面板保存](../../../../frontend/src/views/collectionconfig/datatype/DataTypeFieldPanel.vue#L300) 为独立动作 | 未保存编辑可能未被发布；版本整数未限制正数/递增，主档默认 version 也不证明存在发布记录。需在隔离浏览器/库复核实际使用流程 |
| Q-09 | M-01/03 版本与映射差距，静态确认 | [映射页 loadDetail](../../../../frontend/src/views/collectionconfig/collectiontask/TaskConfigPage.vue#L327) 读 currentVersion 与 queryDataTypeFields 当前字段；[映射保存/确认](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java#L401) 未完整核对发布快照 | 绑定的模板/类型版本与表单实际结构可能不同；未发现设计 §8.5 的自动语义匹配、差异报告、草稿生成闭环 |
| Q-10 | M-01 跨源建表及查询，静态确认/运行待验证 | [createTableIfMissing](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DataSourceServiceImpl.java#L258) 执行目标库 DDL、已有表只比请求列/类型；[getStorageMapping](../../../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/CollectionTaskServiceImpl.java#L583) 按 schema/table LIMIT 1；[Python writer](../../../../data-server/app/tasks/pipeline/writer.py) 按 schema 选择 engine | 不是分布式事务；多数据源同库表名定位不充分；实际 Java/Python 数据源是否一致、DDL失败补偿均待验证。DDL输入不是可直接开放给任意业务调用者的通用契约 |
| Q-11 | M-01 写入策略/幂等，静态确认 | [UI](../../../../frontend/src/views/collectionconfig/collectiontask/TaskConfigPage.vue#L117) 有 OVERWRITE，[writer](../../../../data-server/app/tasks/pipeline/writer.py) 带唯一键时仅支持 UPSERT/APPEND；[normalize](../../../../data-server/app/tasks/pipeline/normalize.py#L96) 批内去重被注释 | OVERWRITE 不能当作可用能力；没有唯一键任何策略走插入，不能承诺幂等；实际数据库唯一索引和写入结果未核验 |
| Q-12 | M-04 基础清洗边界，源码及探针确认 | [clean_rows](../../../../data-server/app/tasks/pipeline/clean.py) 未知规则/空作用字段跳过，数字规则允许 None，NOT_NULL 允许空格，字符串比较可抛 TypeError | 只适合校验过的规则和已标准化数据；没有通用表达式/转换动作/状态控制，输入 rule_version_id 不是发布证明 |
| Q-13 | 测试与环境限制 | 现有采集 Java 测试只有下游 DatasetTemporalMetadataTest；本次无管理主流程专用测试或受控 HTTP/MySQL 环境验证 | 同步、目录维护、配置状态、建表、删除与跨语言执行的端到端结果均尚未验证；迁移文件存在不证明运行库已应用 |
| Q-14 | 交接/版本管理限制 | 当前根忽略规则忽略 docs；任务开始时已有三份跟踪计划文件处于删除状态，未改动这些状态 | 新知识文档本地可用，但默认不会进入 Git 提交；后续共享方式需沿用项目决策，本次没有改忽略规则或强行提交 |

上述“没有发现”的检索边界是当前本地仓库，包括采集 Java API/server/client、共享 Java→Python client、collectionconfig 页面/API/路由、Python app/tasks/schemas/service、迁移、contracts 及现有测试；不覆盖数据库外部对象、未入库脚本或另一个仓库。

## GitNexus 使用及可信边界

- 首先经 HTTP MCP list_repos 与 context 绑定唯一仓库 `exchange-platform`，Docker 路径 `/workspace` 对应当前工作区。初始索引提交 `edc8aa5eab8e2c0560999752f873b7992f7d6518` 落后 HEAD 一次，差异是 ExecutionServiceImpl 与 DataServiceClient 各一行。
- 使用 query 定位 CollectionTaskServiceImpl、DataTopicServiceImpl、DataTypeServiceImpl、Registry、前端类型/主题 API 和 clean_rows；context 查看上述核心服务及清洗函数。规则关键词还命中其他分析域代码，仅以当前源码确认模块归属。
- Docker 包装器首次 status 在沙箱访问 socket 被拒绝，按权限机制重试后成功。检查容器只有 serve 进程、没有分析写入后，运行 `gitnexus-docker analyze --index-only --pdg`，退出 0；未运行宿主机 GitNexus，未改 AGENTS.md/skill。
- 更新后的 list_repos 确认索引提交为当前 HEAD，indexedAt=`2026-12-15T10:50:25.698Z`（UTC，上海 18:50:25）；818 个文件、39,083 节点、82,809 边、977 个流程。
- 分析器仍警告跨语言字段推断拒绝连接（2,035 处），流程枚举存在裁剪（候选入口丢弃 1,164、分支 callees 丢弃 1,293、17 次预算截断）。**索引新鲜不等于调用图完整**；缺失边不能当作不存在业务依赖。
- trace 实际返回两条路径：`syncTaskTemplates → fetchCurrentTaskTemplates`（CALLS 0.9），`BaseCollectTask.clean → clean_rows`（CALLS 0.85）。Feign 路由到 FastAPI 的边界和 DTO 用源码核对，未宣称图谱证明真实网络调用。
- 只编辑文档，不涉及重要符号/公开接口变更，未进行 refactor/impact。编辑后 detect_changes 结果在本文末尾记录；文档被忽略，仍需直接核验文件及源代码未改动。

索引构建日志：`/tmp/task03-01-index.log`。临时文件仅为本机执行证据，可能被清理；长期结论以本文、模块文档及链接源码为准。

## 本次验证记录

环境：Node v22.22.2、Maven 3.9.15、Java 17.0.15、已有 Conda py311 Python。仅用本地依赖，未安装软件，未启动业务服务，未运行采集或访问真实数据库/Redis/第三方源。测试输出放在 `/tmp/task03-01-verification/`。

| 验证 | 实际执行与结果 | 能证明/不能证明 |
|---|---|---|
| Java 采集服务及依赖编译/相邻测试 | 将 backend（不含 target）复制至临时目录；在副本 backend 下运行 `mvn -o -B -ntp -pl data-collection/data-collection-server -am -Dtest=DatasetTemporalMetadataTest -Dsurefire.failIfNoSpecifiedTests=false test`；退出 0，8 个 reactor 模块 SUCCESS，3 tests、0 failures/errors/skips | [DatasetTemporalMetadataTest](../../../../backend/data-collection/data-collection-server/src/test/java/com/exchange/platform/collection/service/DatasetTemporalMetadataTest.java) 以 Mock Mapper 驱动真实 DatasetService，核验字段类型、逻辑→物理映射及财务元数据约束；不是 M-01～04 管理/数据库集成测试。日志 java-test.log |
| Python 下游读取 | data-server 下运行 `timeout --signal=TERM --kill-after=5s 45s /home/deyam/anaconda3/envs/py311/bin/python -B -m unittest discover -s tests -p test_dataset_read_service.py -k DatasetReadTest -v`；退出 0，7 tests、OK | [DatasetReadTest](../../../../data-server/tests/test_dataset_read_service.py) 使用 SQLite 内存夹具、受控 engine，核验参数绑定、字段映射、排序/分页与空/零值读取；选择该类避开本次无须验证的 HTTP 类。日志 python-test.log |
| 前端相邻测试 | frontend 下运行 `node --test tests/dataset-metric-metadata.test.cjs`；退出 0，TAP 报告该文件子测试 pass=1、fail=0 | [脚本](../../../../frontend/tests/dataset-metric-metadata.test.cjs) 包含 Dataset 元数据与指标字段语义断言；本次日志只有文件进程级统计，**不报告为两个独立断言用例已通过**，也不据此宣称采集配置页面交互通过。该文件被 Git 忽略，克隆后未必存在。日志 frontend-test.log |
| 前端构建 | frontend 下运行 `npm run build -- --outDir /tmp/task03-01-verification/frontend-dist`；退出 0 | 页面及 API 进入 Vite 生产编译，存在既有 ::v-deep 弃用提示；不等于 TypeScript 独立类型检查、浏览器或接口验收。日志 frontend-build.log |
| 临时流水线行为探针 | data-server 下运行 `PYTHONPATH=. /home/deyam/anaconda3/envs/py311/bin/python -B /tmp/task03-01-verification/pipeline_probe.py`；退出 0，8 组行为断言通过 | 直接调用真实 clean_rows、normalize_rows、convert_value 与 Pydantic 模型；无 HTTP/数据库/writer/应用启动。探针是本次临时验证，非既有仓库测试。日志 pipeline-probe.log |

8 组探针的具体观察：NOT_NULL+GT_ZERO 组合过滤 None/零/负值；单独 GT_ZERO 保留 None；未知规则透传；空格通过 NOT_NULL；字符串数值比较抛 TypeError；DECIMAL(18,2) 将 1.235 转 1.24；normalize 拒唯一键空值但保留同批重复键；仅给 taskConfig.ruleCodesJson 时不会自动出现 cleaningRules。未单独运行 NON_NEGATIVE 数值分支，其比较条件由源码核验。

未执行事项：真实模板同步、增删改目录/类型/配置、规则版本管理（无已发现入口）、物理表创建/写入、Flyway、真实执行和结果登记、完整 Python/Java 测试套件、浏览器交互及跨语言 HTTP 联调。没有将旧 bootstrap 的测试结果算成本次通过结果。

## 文档与工作区交接检查

文档须保留四个模块的 12 节模板，关键结论以实际源码及上述运行证据为依据；不照抄设计作为交付断言。所有新增内容在 `docs/knowledge/modules/M/`，未复制业务源码到成果中。

最终检查结果：6 份新增文档的相对链接均能解析，4 份模块文档均具备完整的 1～12 节。对核验期间快照记录的 918 个源码、配置、契约和测试文件逐个比较 SHA-256，变化为 0（排除 target/dist/node_modules 等生成目录）。普通 Git 状态仍只有开始时已有的三份计划文件删除，未增加业务文件变更；6 份新增文档均被现有 docs 忽略规则覆盖。

编辑后 HTTP MCP detect_changes(scope=all) 返回 changed_files=3、changed_count=0、affected_count=0、risk_level=low，无 changed_symbols/affected_processes。3 个文件对应原有计划文档删除；此结果不覆盖忽略的新增文档，不能代替文档内容校验。未提交任何文件。

