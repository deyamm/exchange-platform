# 数据库开发规范

## 1. 文档信息

- 规范标识：DB；版本：1.0；核验日期：2026-12-20（Asia/Shanghai）。
- 核验代码基线：master@cbecc5c00e86cd8b2f4d48905f9731debad49b3a。
- 适用范围：MySQL 业务表、Dataset 元数据、持久化访问、Flyway 迁移及规划投资数据设计。
- 文档状态：正式规范；仅“已生效”规则约束适用的新开发/本次修改，待确认规则不具强制效力；不要求追溯改造全部历史代码。
- 主要依据见第 5 节；级别、来源、设计文件状态及冲突处理统一见 [INDEX](INDEX.md)。

## 2. 规范目标及职责边界

本文件维护数据库对象、持久化完整性与迁移；数据业务归属由 [ARCH-003](architecture.md#arch-003) 维护，交换单位由 [API-006](api.md#api-006) 维护，算法计算精度由 [PY-005](python.md#py-005) 维护。不得把设计对象直接当成已有物理表。

## 3. 已有工程实践

两个 Java server 各自维护 Flyway migration 目录：采集 V1～V31、分析 V1～V6。已核验表多用 InnoDB/utf8mb4、snake_case、BIGINT 自增 id 和独立业务 code/唯一键；审计字段与时间精度存在差异。业务库通过 MyBatis-Plus，Python 数据读取使用 SQLAlchemy，采集 writer 负责目标数据写入。当前未连接真实数据库或验证迁移应用状态。

## 4. 开发规范

<a id="db-001"></a>
### DB-001：对象组织及命名沿用所属域

- 规则级别：SHOULD。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：表/列用既有 snake_case，常见唯一索引 uk_*、查询索引 idx_*，按所属 schema/模块既有风格命名。管理表常用自增 id，但已发布证券扩展表以 asset_code 唯一约束组织，交易日历以 cal_date 为主键，不建立全库统一主键方案。可用前缀区分业务（app_、md_、tag_），不要求所有历史表统一加前缀或改名。新增对象在所属 server 的 migration 中定义，不另建无必要数据库。
- 适用范围：新增数据库对象。
- 参考依据：[E1](#db-e1)、[E2](#db-e2)、[E3](#db-e3)、[E10](#db-e10)。

<a id="db-002"></a>
### DB-002：区分主键、业务键和快照引用

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：管理类对象沿用 BIGINT 自增技术 id 与稳定业务编码分离的既有模式；已发布主数据/日历按实际自然键约束，不额外强加 id。task_code+version_no、run_id、snapshot_id、result_id 等按各自唯一约束使用。不得以名称当键或靠当前主档推断历史版本；复合标的身份包含类型和完整编码。JSON 内引用也须由所属服务校验有效性。
- 适用范围：主档、版本、结果与关联。
- 参考依据：[E2](#db-e2)、[E3](#db-e3)、[E4](#db-e4)、[E10](#db-e10)；接口引用 [API-004](api.md#api-004)。

<a id="db-003"></a>
### DB-003：按业务字段选择类型和精度

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：新增字段依据现有相邻对象、取值范围和契约选择 VARCHAR 长度、JSON/TEXT、DATETIME 精度和可空性；不可机械套用同一长度。提醒阈值/值沿用 DECIMAL(38,18)，app_result.executed_at 为 DATETIME(3)，普通审计常用 DATETIME；这些都不是全系统金额/时间统一标准。新增金额、价格、数量、权重须在设计中明确单位、范围、舍入和缺失，不能因现有阈值精度直接决定未来账本精度。
- 适用范围：新字段和数值持久化。
- 参考依据：[E2](#db-e2)、[E3](#db-e3)、[E4](#db-e4)；未来精度见 DB-Q1。

<a id="db-004"></a>
### DB-004：唯一性作为并发完整性兜底

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：保存前的存在检查不能替代数据库唯一约束；有明确业务唯一性的对象按已有模式建立唯一键，并让 Service 处理并发冲突。请求号、消息 evaluation_key、快照 run_id、标签来源复合键分别维持各自幂等范围。未发现统一外键体系，不要求本次引入，但服务必须保护引用及删除条件。
- 适用范围：新增写入及幂等对象。
- 参考依据：[E1](#db-e1)、[E3](#db-e3)、[E5](#db-e5)；具体并发处理 [JAVA-006](java.md#java-006)。

<a id="db-005"></a>
### DB-005：状态、审计与来源保留对象语义

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：保留所属对象的状态枚举映射，TINYINT、VARCHAR、BOOLEAN 不混猜；停用、未生效、失败、删除不同义。审计按已有 created_at/updated_at/created_by/updated_by 能力设置，缺省 system 不代表真实认证用户；来源记录区分 MANUAL/RULE 等身份。不得为统一风格给所有表引入 deleted 字段或自动逻辑删除。
- 适用范围：状态、删除、来源与审计。
- 参考依据：[E2](#db-e2)、[E5](#db-e5)、[E6](#db-e6)。

<a id="db-006"></a>
### DB-006：跨模块访问与事务范围

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：业务访问遵循 [ARCH-003](architecture.md#arch-003)，读取 Dataset 使用可信定义和受控 reader，不绕过模块直接改表。一个本地业务写事务覆盖应同时成功的主/子表与关联；HTTP、Python 写入和目标库 DDL 不因 Java @Transactional 自动成为同一事务，必须分别定义失败/补偿与验证边界。
- 适用范围：持久化边界与跨源操作。
- 参考依据：[E1](#db-e1)、[E7](#db-e7)；[JAVA-005](java.md#java-005)。

<a id="db-007"></a>
### DB-007：版本、快照及历史数据区别

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：执行依据写入 execution_config_snapshot，分析回看读取 app_result 中保存的请求/结果/元数据；不能读取当前配置重建原结果。Dataset 当前定义、主数据当前成员、配置版本号均不自动代表历史数据版本。历史来源需保留可见时间/输入快照或不可变来源引用。现有模板同号版本可变属于差异，不扩展为目标版本规则。
- 适用范围：已有快照/历史访问及扩展。
- 参考依据：[E3](#db-e3)、[E4](#db-e4)、[E8](#db-e8)。

<a id="db-008"></a>
### DB-008：迁移与历史兼容

- 规则级别：MUST。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：schema 变更通过所属服务既有 Flyway V<序号>__<说明>.sql，变更前核对目录版本与目标库实际应用记录；已应用脚本不改写，增量迁移说明默认值、空值、索引及旧数据兼容。历史脚本存在不证明生产已执行；遇旧脚本已被修改的情况先核实，不自动 repair/clean 或清库。
- 适用范围：后续数据库结构变更；本次不执行迁移。
- 参考依据：[E1](#db-e1)、[E2](#db-e2)；[SEC-009](security.md#sec-009)。

<a id="db-009"></a>
### DB-009：查询范围与受控映射

- 规则级别：SHOULD。
- 规则来源：现有成熟实践。
- 生效状态：已生效。
- 规则内容：数据访问显式列与条件、分页上限和稳定顺序；根据实际筛选/排序设计索引，用真实计划验证性能，不由图谱推断。动态 schema/table/column 必须可信绑定并按 [SEC-004](security.md#sec-004) 校验；值参数绑定。不能为取单页先无界加载全部事实；确需完整计算结果时按专门受控读取和任务边界处理。
- 适用范围：新查询、批处理和动态 Dataset。
- 参考依据：[E7](#db-e7)、[E4](#db-e4)。

<a id="db-010"></a>
### DB-010：投资版本与账户事实的目标存储约束

- 规则级别：MUST。
- 规则来源：已确认设计约束。
- 生效状态：已生效。
- 规则内容：策略/模板/实现发布版本不可变，业务状态与代码文件状态分开；历史代码删除不删版本、任务及结果。P 保存独立组合配置记录、调仓记录及理论快照，账户组合从 H 派生且不另存成员账。H 统一拥有资金/持仓/成交并由受信事务提交，每次回测尝试使用专属历史账户，与日常及其他尝试隔离；原结果回看不依赖代码仍可执行。物理表可合并/拆分，但逻辑身份和生命周期必须保留。
- 适用范围：后续 P/S/B/H 数据模型，当前尚未建设。
- 参考依据：[E9](#db-e9) §4.3.4、§5.2、§7、§9、§13。

<a id="db-011"></a>
### DB-011：投资账务精度和持久化详细设计

- 规则级别：SHOULD。
- 规则来源：新增规范建议。
- 生效状态：待确认。
- 规则内容：新增账本、任务明细、输入版本、归档及制品元数据的物理表、金额/成本精度、舍入顺序、账户并发控制需详细设计确认后实施；暂不规定全库 Decimal 类型或统一乐观锁字段。
- 适用范围：投资核心数据落地前。
- 参考依据：[E9](#db-e9) §3.3、§4.3.4、§7、§12；DB-Q1/DB-Q2。

## 5. 典型参考实现与依据

<a id="db-e1"></a>
- E1：[采集迁移目录](../../backend/data-collection/data-collection-server/src/main/resources/db/migration/) — V1～V31；V14 task_run、V15 execution_config_snapshot、V26 dataset_metadata。
<a id="db-e2"></a>
- E2：[分析配置表](../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V1__application_config_management.sql) — id/code、审计与指标来源。
<a id="db-e3"></a>
- E3：[提醒表](../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V3__create_alert_message.sql) — DECIMAL(38,18)、config_version、evaluation_key 和复合唯一性。
<a id="db-e4"></a>
- E4：[应用结果表](../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V2__application_display_management.sql) — result_id 唯一、JSON 及执行时间索引。
<a id="db-e5"></a>
- E5：[标签表及有效视图](../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V6__target_tags.sql) — 来源隔离、世代、租约和读视图。
<a id="db-e6"></a>
- E6：[审计填充](../../backend/common/common-service-starter/src/main/java/com/exchange/platform/common/server/config/MybatisMetaObjectHandler.java) — created/updated 自动填充与 system 缺省。
<a id="db-e7"></a>
- E7：[Python 受控 reader](../../data-server/app/service/analytics/dataset_read_service.py) — 单 Dataset、参数化值、标识符校验与页长。
<a id="db-e8"></a>
- E8：[M 遗留问题](../knowledge/modules/M/03-01-issues.md) — Q-01/09/10：版本、映射、跨源建表边界。
<a id="db-e9"></a>
- E9：[投资研究与管理概要设计 V1.0](../baseline/planned/投资研究与管理概要设计说明_V1.0.md) — §4.3.4、§5.2、§7、§9、§12～13；目标逻辑对象不等于物理表已实现。
<a id="db-e10"></a>
- E10：[已发布主数据与交易日历](../../backend/data-analytics/data-analytics-server/src/main/resources/db/migration/V5__securities_master_data.sql) — 证券扩展表无自增 id、asset_code 唯一约束；日历自然主键 cal_date。

参考入口用于理解对应场景，不代表整个文件的每种历史写法都被推荐。

## 6. 当前实现边界

- 多种状态存储、审计默认值和 DATETIME 精度并存；曾有删除 deleted 列迁移，不存在全库统一软删除制度。
- 管理表自增 id、证券扩展表业务唯一键和日历自然主键并存，均应按对象语义保留；不把任一模式推广为全库迁移目标。
- 某些 V 文件头部注释序号与实际文件名不同；Flyway 身份以文件名和实际应用记录为准。
- 模板同步在输出字段哈希未变时可能改写同号版本；Dataset/主数据当前态不能保证历史复现。
- 现有迁移有 CREATE IF NOT EXISTS，不代表任意历史脚本可重跑、可在任意版本库安全应用；未验证真实库 schema、外键、数据量或迁移 checksum。

## 7. 待确认事项

<a id="db-q1"></a>
- **DB-Q1**：未来账户金额/价格/成本/权重的物理类型和舍入实现需在详细数据设计中明确（DB-011）。业务计算口径以需求 §12.7～12.8、概要 §3.3/§7 为准；实现须用成交、分红及重复事件场景验证。
<a id="db-q2"></a>
- **DB-Q2**：投资任务/账本/历史输入表、并发隔离、归档与迁移兼容方案需由详细数据设计明确。实现按概要 §7 的对象归属及生命周期逐项落实，不套用 app_result JSON 代替账户事实。

## 8. 规范维护要求

规则的级别、来源或生效状态变化按 [INDEX 的维护约定](INDEX.md#maintenance) 留存依据与影响。只维护本文件责任范围；跨文件规则引用其主维护位置。修改共享契约前核对调用方及历史数据，不以本规范授权无关重构或生产数据操作。

