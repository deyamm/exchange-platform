# 独立组合主档（D1及D7 G1）

首次使用：TASK-P-01-001；TASK-P-02-001接通草稿成员。资源前缀 `/api/v1/research/portfolios`，沿用 ApiResponse 与 PageResult（records）。成员细节见[草稿契约](portfolio-draft.md)，发布及完整配置见[配置契约](portfolio-configuration.md)，G4原快照见[估值契约](portfolio-valuation.md)。

- `GET /capabilities`：MarketAssetType 全量能力，组合本期仅支持 STOCK/INDEX；计算属性 TRADABLE/INDICATOR，空集合属性为 null。先拒绝可交易/指标混类，再拒绝本期不支持类别。
- `GET /`：keyword（名称/编码）、portfolioType、source、assetType、status，pageNo≥1、pageSize 1～100。按 createdAt DESC、id DESC 稳定排序。现有主档支持 CUSTOM/STRATEGY、INDEPENDENT；ACCOUNT为合法筛选但派生视图尚未接入。
- `GET /{id}`：稳定字符串身份；编码不作为路径身份。详情及列表含服务端 capabilities、当前草稿真实memberCount、最近有效成功快照的latestNavDate/netValue/returnRate（当日收益）；没有成功快照时为null及缺失原因。
- `POST /`：code（1～64，字母数字下划线连字符，转大写）、name（去首尾空白后1～100）、description（≤1000，可null）、assetTypes（MarketAssetType数组，可空，不重复）、benchmark（可null，否则 targetType=INDEX + 完整 targetCode）。source/portfolioType省略时仍为 INDEPENDENT/CUSTOM；STRATEGY另见下节。服务端生成id，DRAFT，version=1。
- `PUT /{id}`：全量替换上述基础字段，额外必填 version≥1；code不可变。null description/benchmark用于清空。归档不可编辑。
- `POST /{id}/copy`：仅CUSTOM，code、name、version（源版本）；原子读取源基础字段及草稿成员，生成新身份/DRAFT/version=1；可复制归档主档；基准/成员重新校验，比例和顺序保留，不复制运行历史；失败整体回滚。
- `POST /{id}/archive`、`DELETE /{id}?version=n`：版本必填，归档允许DRAFT/PUBLISHED；删除仅从未发布过的DRAFT（fixedAssetType=null）。归档保留身份，ARCHIVED仅查询/复制。无撤销归档。

所有主档持久化写入在P本地事务内；创建的可选基准/静态准入在短提交事务外。版本不匹配40902；并发/重复编码40901，数据库唯一键为最终依据。创建及复制重试相同编码返回冲突，不创建第二对象，不提供自动重放；requestId只用于追踪。归档/删除重试明确返回状态冲突/不存在。写操作串行锁定同一主档并复核版本，避免编辑、归档、复制及删除竞争。

业务错误40001输入/资产规则、40401不存在、40901编码冲突、40902版本冲突、40903生命周期拒绝、50301已发布基准数据不可用。Bean Validation错误沿用公共4001/4002。未选基准不调用A；选择时经MasterDataClient已发布MARKET_ASSET_INDEX精确查询assetCode，保留assetCode/assetName语义，不信任客户端名称。不可查询、缺失、重复或已终止/未开始的指数均拒绝，原主档事务不产生部分修改。

表 `research_portfolio` 只存主档、类别集合、基准身份、生命周期和本地乐观版本。id、code分别主键/唯一键；asset_types以规范枚举顺序逗号分隔（≤128）；所有时间列为UTC DATETIME(3)，响应为带Z的Instant。迁移不执行业务库创建。G2已接通真实成员计数、非空复制/清理；成员写入亦递增主档version，删除同时清理草稿成员。未限定类别时按首成员推导计算属性，类别筛选亦包含成员；清空后属性未知，修改主档类别不能与存量成员冲突。G3已增加PUBLISHED状态、永久fixedAssetType及发布历史删除守卫、归档受信时刻/截止事实；G4增加最近成功快照和截止日估值，不用主档字段伪造这些事实。

仅沿现有个人平台访问边界，不声明服务端多用户身份或对象授权已建设。本任务不改全站认证。

TASK-P-03-001兼容扩展：PortfolioView新增fixedAssetType（null或STOCK/INDEX）；status允许PUBLISHED，已发布仍可编辑基础字段与草稿，但声明类别集合不可再更改。首次发布撤销回DRAFT后仍保留类别锁及历史，不能删除。主档行锁/version与配置和G4日事务共用。完整状态/归档及重试规则见配置契约；G4摘要只读P原快照，失败尝试不改变最近成功结果，归档仍可补齐冻结截止日。

## D7 G1固定策略关联

[TASK-P-01-002](../development/tasks/P/TASK-P-01-002.md#verification)兼容增加STRATEGY/INDEPENDENT。创建必填`strategyId`和明确三段`strategyVersion`；服务端读取S原发布版本，经`inspectConfiguration(INDEPENDENT_PORTFOLIO)`校验完整固定闭包、构建、制品和环境能力。类别继承原版本，本期仅STOCK；assetTypes只允许省略、空集合或相同STOCK，其他覆盖拒绝。不接收参数、成员、账户、versionId等未知字段；未知主档字段HTTP 400。CUSTOM不能带策略关联，ACCOUNT不能创建。

列表/详情兼容新增`strategyId/strategyVersion/strategyVersionId`，CUSTOM均为null。STRATEGY编辑须原样带回类型、固定策略及STOCK类别；编码、类型、类别、绑定不可改，仅名称/说明/可选基准可维护。停用不妨碍未归档组合编辑基础资料。尚未建立终身运行实例/发布历史的DRAFT策略组合可按原version删除；DRAFT/PUBLISHED可归档；归档不可恢复/删除/复制。服务端拒绝所有策略组合复制、草稿读写/校验/等权、手工配置提交/撤销，不依赖页面隐藏。G2允许按正式P生效配置顺序估值，空主档仍拒绝；不是手工改写配置。

`GET /{id}/strategy`返回`{fixed: StrategyVersionView, strategyStatus, artifactsRetained, diagnostic}`，只读本地原版本及制品保留观测，不执行检查/evaluate或读取行情。原versionId必须一致，不跟随新发布/改名；停用或制品清理后原配置仍可读，明确诊断。`artifactsRetained`不代表运行或数据就绪。

V23给`research_portfolio`增加不可变策略身份/版本/原versionId列和(versionId,status)索引，不修改既有CUSTOM行或历史迁移。创建在锁外完成静态准入后，以独立READ_COMMITTED短事务取得artifact gate，重查根及全部传递子版本ACTIVE/原字节保留，再写主档。归档/删除遵循gate→P行NOWAIT；遇到基础编辑持锁返回40901，避免gate等待可选基准远程读取。普通资料编辑只取P行锁，不更改绑定或活跃保护；清理只读取gate保护的引用事实。SQL失败整体回滚，保护规则见[S清理契约](strategy-implementation-v1.md#d5-cleanup)。

G1不创建S实例、事件、决策、配置、快照或H/B对象，不把空成员和无净值解释为已运行。运行控制/采用/反馈由D7 G2接入，账户派生查询由G4接入；任务完成不表示完整P-01或D7完成。

D7/G2由`PortfolioStrategyService`统一运行期归档：锁外准备日历，gate→S实例NOWAIT→P行NOWAIT内停止/取消待生效/归档及截止一起提交；暂停/未归档仍保护制品，归档不能恢复。基础资料可在PUBLISHED维护，不改固定关联。终身绑定建立后即使尚未发布也不可删除。原GET固定定义、实例及采用均不触发执行，`diagnostic`仅说明本地已建实例/停用/制品状态，不承诺来源就绪；协议见[策略采用](portfolio-configuration.md#d7-g2策略采用及运行控制)。
