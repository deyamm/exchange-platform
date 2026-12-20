# Java 开发规范

## 1. 文档信息

- 规范标识：JAVA；版本：1.1；规则更新日期：2026-12-20（Asia/Shanghai）。
- 核验代码基线：master@cbecc5c00e86cd8b2f4d48905f9731debad49b3a。
- 适用范围：backend/ 的 Java 17、Spring Boot 2.7.18、Spring Cloud 2021.0.9、MyBatis-Plus 业务工程。
- 文档状态：正式规范；仅“已生效”规则约束适用的新开发/本次修改，待确认规则不具强制效力；不要求追溯改造全部历史代码。
- 主要依据见第 5 节；级别、来源、设计文件状态及冲突处理统一见 [INDEX](INDEX.md)。

## 2. 规范目标及职责边界

本文件维护 Java 内部分层、校验、事务、并发、版本与服务调用实现；响应/错误交换引用 api，数据模型及迁移引用 database，业务归属引用 architecture。禁止从旧 Service 中的偶然写法推导全工程强制模式。

## 3. 已有工程实践

Maven 聚合 common-core/common-service-starter、采集/分析/投资研究各自的 api/client/server、data-service-client 与 gateway 共 13 模块。投资研究目前为工程骨架及少量 DTO；M/A 成熟入口以 Controller 接请求、Service 编排、Mapper 数据访问，DTO/record/View 与 Entity 分开，并通过 converter 做映射。存在 Java 编译、JUnit 单元和需显式启用的临时 MySQL/Redis 集成测试，历史结果不代表当前 13 模块全部验证通过。

## 4. 开发规范

<a id="java-001"></a>
### JAVA-001：按 Maven 模块与业务包组织

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：复用 com.exchange.platform 下所属 analytics/collection/research/common/data.client 包；对外请求/响应及枚举在所属 -api，Feign 在 -client，Controller/Service/Mapper/Entity/Converter 在 -server。新增重要共享符号先核对 GitNexus context 与源码调用方，跨模块依赖方向遵循 [ARCH-004](architecture.md#arch-004)。
- 适用范围：新增类、包和共享符号修改。
- 参考依据：[E1](#java-e1)、[E2](#java-e2)。

<a id="java-002"></a>
### JAVA-002：命名及对象职责

- 规则级别：SHOULD。
- 规则来源：现有成熟实践；Service 组织约定于2026-12-19由用户明确补充。
- 生效状态：已生效。
- 规则内容：类/接口 PascalCase，方法/字段 camelCase，常量 UPPER_SNAKE_CASE；沿用 Controller、Service、ServiceImpl、Mapper、Request、View/DTO 等相邻命名。新增及本次调整的业务 Service 采用接口与实现分离，目录与注入方式遵循 JAVA-003；既有单类服务只作为历史差异，不作为新增实现模板。Entity 映射表结构，Request 表达输入，View 表达对外读模型，内部计划 DTO 表达跨语言契约；不直接把 Entity 作为任意接口模型。
- 适用范围：Java 命名和数据对象。
- 参考依据：[E2](#java-e2)、[E3](#java-e3)、[E4](#java-e4)。

<a id="java-003"></a>
### JAVA-003：Controller、Service、Mapper 分工

- 规则级别：MUST。
- 规则来源：现有成熟实践；Service 接口与实现组织为2026-12-19用户明确要求。
- 生效状态：已生效。
- 规则内容：Controller 负责路径、绑定、触发校验和统一响应；业务校验、状态迁移、引用和跨服务编排在 Service；Mapper 只做所属数据查询/更新，不承担 HTTP 或算法编排。业务 Service 接口放在所属 `service` 目录，实现类命名为 `XxxServiceImpl` 并放在 `service/impl`，通过 `implements XxxService` 实现；Controller 和业务消费者依赖接口，Spring `@Service` 及有效事务注解放在实现类或其实现方法。为此拆分时保持业务方法签名、事务边界和行为不变。既有 support 中的解析、转换等辅助组件不因本条强制增加接口层。复杂可信计划在 support/适配组件内集中，禁止各 Controller 自己拼物理绑定或重复计算。
- 适用范围：业务请求与持久化分层。
- 参考依据：[E2](#java-e2)、[E5](#java-e5)、[E6](#java-e6)。

<a id="java-004"></a>
### JAVA-004：字段转换与双层校验

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：优先复用 converter 与明确字段映射；部分更新区分未提供/null/清空，先核对 MyBatis 更新策略，不因 copyProperties 默认行为改坏字段。Bean Validation 注解通过 @Valid/@Validated 等实际入口触发；Service 再校验引用存在、启停、版本、跨字段和运行条件，不能仅信前端。业务失败沿用 BusinessException 及 [API-008](api.md#api-008)，不吞异常返回空成功。
- 适用范围：请求、Entity/View 转换和业务校验。
- 参考依据：[E2](#java-e2)、[E3](#java-e3)、[E7](#java-e7)。

<a id="java-005"></a>
### JAVA-005：明确本地事务和远程副作用

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：需要同时成功的主表/关联/版本/运行态写操作放在所属 Service 的有效 Spring 事务边界，按实际异常类型确定 rollbackFor。核对代理调用和自调用，图中有 @Transactional 不证明生效。远程 HTTP/Python 写入、目标库 DDL/文件提交不是本地事务参与者；为失败或重复定义可查询状态与补偿，不能报告自动跨服务回滚。
- 适用范围：多表写入、执行控制和跨源操作。
- 参考依据：[E8](#java-e8)、[E4](#java-e4)、[DB-006](database.md#db-006)。

<a id="java-006"></a>
### JAVA-006：并发回写与幂等以业务身份保护

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：复用对应业务已有唯一键、版本校验、租约/条件更新和冲突处理，明确重试范围。提醒/标签在计算后回写前复核配置版本、绑定、激活世代和租约；迟到输出不能覆盖新配置。查后插必须处理唯一冲突，进程内锁不宣称跨实例正确；requestId 的交换语义见 [API-009](api.md#api-009)。
- 适用范围：异步回调、消息、标签及持久快照。
- 参考依据：[E4](#java-e4)、[E7](#java-e7)、[E9](#java-e9)；[DB-004](database.md#db-004)。

<a id="java-007"></a>
### JAVA-007：主档、配置版本、执行与结果分层

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：区分可编辑主档/配置、版本引用、当次输入快照、运行记录和持久结果。分析回看走快照，不重取最新数据；采集依执行快照构造请求，不能用当前配置替代原运行。新增投资版本遵循 [DB-010](database.md#db-010)，不可沿用旧模板同号更新来声称不可变。状态和枚举边界按 [API-010](api.md#api-010)。
- 适用范围：版本管理、执行控制、分析服务。
- 参考依据：[E8](#java-e8)、[E9](#java-e9)、[E10](#java-e10)。

<a id="java-008"></a>
### JAVA-008：外部服务与 Python 适配

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：通过既有 DataServiceClient 或所属 client 调用外部接口；明确受理/终态、超时、错误转换、返回版本/证据验证。Java 编译可信数据依赖，不接收用户给的任意物理映射；复用统一时间分析 Service，不在 Java 再写另一套指标算法。响应 DTO、Pydantic 和消费者按 [API-007](api.md#api-007) 同步。
- 适用范围：跨语言及业务 client。
- 参考依据：[E5](#java-e5)、[E6](#java-e6)、[ARCH-006](architecture.md#arch-006)。

<a id="java-009"></a>
### JAVA-009：通用服务和数值能力复用

- 规则级别：SHOULD。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：优先使用 common-core 的结果/异常/枚举和 common-service-starter 的请求追踪、MyBatis 等装配；业务通用能力通过既有 MarketTargetService、Dataset metadata client、AnalysisSnapshotStore 等复用。十进制解析用字符串构造 BigDecimal，禁止经 double 中转后宣称精度无损；计算和传输口径引用 [PY-005](python.md#py-005)、[API-006](api.md#api-006)。
- 适用范围：公共基础及数值适配。
- 参考依据：[E1](#java-e1)、[E5](#java-e5)、[E9](#java-e9)。

<a id="java-010"></a>
### JAVA-010：日志与复杂规则说明

- 规则级别：SHOULD。
- 规则来源：新增规范建议。
- 生效状态：已生效。
- 规则内容：按既有 SLF4J 参数化日志记录 requestId/runId/executionId、状态变化和失败原因；复杂版本校验、指纹、排序、事务及时间规则注释说明业务原因和边界。避免复制全请求/结果到日志；敏感字段遵循 [SEC-001](security.md#sec-001)、[SEC-006](security.md#sec-006)。不将 printStackTrace 或宽泛 RuntimeException 作为新代码模板。
- 适用范围：诊断、异常与代码注释。
- 参考依据：[E2](#java-e2)、[E7](#java-e7)、[E11](#java-e11)。

<a id="java-011"></a>
### JAVA-011：未来运行提交边界需先明确

- 规则级别：SHOULD。
- 规则来源：新增规范建议。
- 生效状态：待确认。
- 规则内容：投资事件提交、账户并发版本、执行租约和任务重试的具体接口及事务实现待详细设计；不引入未经确认的全局分布式事务、统一锁服务或所有表乐观锁字段。
- 适用范围：后续投资任务及账户提交。
- 参考依据：[E12](#java-e12) §4.3.2、§5.2、§6～7、§9、§12；JAVA-Q1。

<a id="java-012"></a>
### JAVA-012：可读格式与显式局部类型

- 规则级别：MUST。
- 规则来源：已确认设计约束（2026-12-19用户明确要求）。
- 生效状态：已生效。
- 规则内容：Java 使用4空格缩进、LF换行；方法、构造器、控制分支与异常处理展开为便于逐行阅读的代码块，不将多个独立语句挤在一行。`if/else/for/while` 使用大括号，长参数列表、条件和链式调用按语义换行，同级内容对齐，逻辑段落以空行分隔。局部变量及 try-with-resources 显式声明其实际适用类型（含泛型），不得使用 `var` 进行类型推断；可使用恰当的接口或父类型表达契约，不要求依赖具体实现类型。沿用现有框架、record 和构造器注入，不为格式统一引入新框架或改写无关历史文件。
- 适用范围：新增及本次修改的Java业务代码和测试代码。
- 参考依据：本次明确代码整理要求；分层与事务见 JAVA-003/005。

<a id="java-013"></a>
### JAVA-013：类、方法及关键过程注释

- 规则级别：MUST。
- 规则来源：已确认设计约束（2026-12-19用户明确要求）。
- 生效状态：已生效。
- 规则内容：为类、接口及显式声明的方法、构造器添加简洁注释，说明职责、输入输出语义或关键约束；对并发校验、事务、远程依赖、状态切换及快照转换等关键过程补充原因和边界。对外契约和可复用方法优先使用Javadoc，注释须与实现一致，避免逐行复述赋值和语法。仅按业务职责拆分；Service接口与实现分离不意味着为每个辅助方法新增类、接口、工厂或多层委托。
- 适用范围：新增及本次修改的Java类、接口、方法与关键业务流程。
- 参考依据：本次明确注释和有限拆分要求；日志规则仍见 JAVA-010。

## 5. 典型参考实现与依据

<a id="java-e1"></a>
- E1：[父 POM](../../backend/pom.xml) — 版本和模块；沿用 javax.validation 与 Spring Boot 2 的工程事实。
<a id="java-e2"></a>
- E2：[筛选 Controller](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/controller/ScreeningController.java) — 绑定、校验、Service 委托及响应。
<a id="java-e3"></a>
- E3：[指标转换](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/converter/MetricConverter.java) — Request/Entity/View 的字段转换参考，不是强制使用新映射框架。
<a id="java-e4"></a>
- E4：[标签服务](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/TagService.java) — 具体服务类、事务和业务状态。
<a id="java-e5"></a>
- E5：[统一分析 Service](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/MetricAnalysisService.java) — 计划编译、BigDecimal、可信绑定、能力及证据校验。
<a id="java-e6"></a>
- E6：[Python Feign client](../../backend/data-service-client/src/main/java/com/exchange/platform/data/client/DataServiceClient.java) — 路径、DTO 和 executeTaskRunByServer。
<a id="java-e7"></a>
- E7：[提醒规则服务](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/impl/AlertRuleServiceImpl.java) — 输入校验、配置版本和评估提交。
<a id="java-e8"></a>
- E8：[采集执行服务](../../backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/ExecutionServiceImpl.java) — 创建快照、请求受理、回调归集；远程调用处于历史事务内不构成跨服务事务。
<a id="java-e9"></a>
- E9：[快照存储](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/service/support/AnalysisSnapshotStore.java) — 唯一冲突处理和原结果读取。
<a id="java-e10"></a>
- E10：[标签来源 Mapper](../../backend/data-analytics/data-analytics-server/src/main/java/com/exchange/platform/analytics/mapper/TargetTagSourceMapper.java) — 单来源 FOR UPDATE 与显式清空租约；配置/版本复核由持锁的业务提交路径完成，不能把 Mapper 自身当成完整并发协议。
<a id="java-e11"></a>
- E11：[统一异常处理](../../backend/common/common-service-starter/src/main/java/com/exchange/platform/common/server/advice/GlobalExceptionHandler.java) — 既有错误转换，printStackTrace 为历史差异。
<a id="java-e12"></a>
- E12：[投资研究与管理概要设计 V1.0](../baseline/planned/投资研究与管理概要设计说明_V1.0.md) — 目标对象归属、可信计划、事务和并发边界；不表示相关业务服务已落地。

参考入口用于理解对应场景，不代表整个文件的每种历史写法都被推荐。

## 6. 当前实现边界

- 既有 CollectionTaskServiceImpl 中存在通用 RuntimeException、同号模板版本更新及删除引用保护不足，不能作为成熟版本规范。
- 部分 DTO 注解与 Controller 校验触发不一致；日志有完整请求、统一异常有 printStackTrace；本次不修复。
- ExecutionServiceImpl 在本地事务内请求 Python，目标库 DDL 也有跨源边界；@Transactional 不提供分布式一致性。
- 既有TagService未采用接口与实现分离，这是历史组织差异，不免除新增或本次调整业务Service的JAVA-003要求；不据此批量重构其他历史服务。Java DTO同时有record/Lombok/普通类，不强推单一对象生成风格。

## 7. 待确认事项

<a id="java-q1"></a>
- **JAVA-Q1**：未来账户提交、事件版本冲突与执行租约的锁粒度/事务接口待定。影响重复入账与竞态；建议依实际流程给出原子提交及失败重试方案后确认，先遵循设计的语义边界。

## 8. 规范维护要求

规则的级别、来源或生效状态变化按 [INDEX 的维护约定](INDEX.md#maintenance) 留存依据与影响。只维护本文件责任范围；跨文件规则引用其主维护位置。修改共享契约前核对调用方及历史数据，不以本规范授权无关重构或生产数据操作。


2026-12-19增量：按用户明确要求调整JAVA-002/003，新增JAVA-012/013，约束可读格式、显式类型、Service接口/实现目录及必要注释。仅适用于新增和授权修改范围，不作为全仓历史重构或业务行为调整授权。
