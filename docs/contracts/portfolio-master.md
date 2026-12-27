# 组合主档与统一只读查询（D1及D7）

首次使用：TASK-P-01-001；TASK-P-02-001接通草稿成员。资源前缀 `/api/v1/research/portfolios`，沿用 ApiResponse 与 PageResult（records）。成员细节见[草稿契约](portfolio-draft.md)，发布及完整配置见[配置契约](portfolio-configuration.md)，G4原快照见[估值契约](portfolio-valuation.md)。

- `GET /capabilities`：MarketAssetType 全量能力，组合本期仅支持 STOCK/INDEX；计算属性 TRADABLE/INDICATOR，空集合属性为 null。先拒绝可交易/指标混类，再拒绝本期不支持类别。
- `GET /`：keyword（名称/编码）、portfolioType、source、assetType、status，pageNo≥1、pageSize 1～100。来源为首排序键（INDEPENDENT在先），各来源按 createdAt DESC、id DESC 稳定排序；同一只读事务 COUNT + 本页 LIMIT/OFFSET，不全量合并，total为所选来源总数。支持 CUSTOM/STRATEGY、INDEPENDENT/ACCOUNT；独立状态DRAFT/PUBLISHED/ARCHIVED，账户状态ENABLED/DISABLED。不匹配的来源/状态组合返回0条。
- `GET /{id}`：稳定字符串身份；编码不作为路径身份。详情及列表含服务端 capabilities；独立来源提供当前草稿真实memberCount、最近有效成功快照的latestNavDate/netValue/returnRate（当日收益），没有成功快照时为null及缺失原因；账户来源见下节。兼容新增accountId，独立来源为null。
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


<a id="d7-account"></a>
## D7/G4 日常账户派生只读来源

每个服务器个人归属（`account.owner-id`，默认PERSONAL）的DAILY账户恰有一个`ACCOUNT:<H账户ID>`身份，无P主档/成员行；编码、名称、说明、基准、状态、version和时间继承H，类型继承CUSTOM/STRATEGY。换管理方式、策略或固定版本不换身份；HISTORICAL、其他owner和缺失账户拒绝，不能从HTTP覆盖归属。assetTypes/fixedAssetType为STOCK，calculationProperty为TRADABLE，memberCount为H当前非零实际持仓数；策略关联取当前H固定binding。所有capabilities=false。

`GET /{id}/account?pageNo=1&pageSize=20`（1～100）返回`AccountPortfolioView.Detail`：source含H AccountView、原策略ID/版本/版本ID、latestSnapshot摘要、已保存原收益的netValue/returnRate/returnId及缺失原因；positions是当前H持仓分页（assetCode升序），含实际数量/冻结量、平均成本、剩余成本、已实现盈亏及费用。当前市值/权重只在最新H原日终VALID且accountVersion等于当前修订时引用，valuationDate保留该原日终交易日；比例为0～1的18位十进制字符串。纯现金当前总资产直接取实际现金，正总资产现金权重为1；零总资产权重未知。缺失/失效/修订不符时当前市值/权重为null并诊断，原快照的ID/日期/金额仍保留。当前账务businessTime与原日终日期分列，不把原日终持仓冒充当前数量。

统一摘要的净值/当日收益只引用已有H收益原结果：选endDate/createdAt/id倒序最近原结果，须CURRENT且有与最新VALID原快照ID及交易日一致的VALID点；保留原returnId，不推导份额净值，不回退其他旧日。缺失时latestNavDate/netValue/returnRate为null及原因。CURRENT仅说明原引用未变，不代表行情最新或比较可用。P不新建账户估值/净值账，无配置依据时不提供配置权重或偏离。

原日终历史和明细沿H `GET /accounts/{accountId}/snapshots[/{snapshotId}]`按原ID读取；前端`/account?account=<H账户ID>`直达原账户。原读与当前投影请求独立，依赖中断不遮蔽已保存H原件。统一来源查询遇H持久化故障明确失败，显式INDEPENDENT查询仍可独立使用，不静默丢失账户行。

创建source=ACCOUNT被拒绝；P编辑/复制/草稿保存及校验/等权/配置提交及撤销/运行控制及采用/归档/删除/估值全部在服务层拒绝该身份（40001）。独立草稿、配置、策略状态及P快照GET同样不接受ACCOUNT，防止混读账本。统一GET不进行同步、交易、行情/Runner调用、日终形成或收益重算；H快照/收益GET使用非锁定归属校验，同一只读事务读一致修订，写路径继续按原H账户锁序执行。证据见[TASK-P-01-003](../development/tasks/P/TASK-P-01-003.md#verification)，任务交付不等于P/H整模块或D7出口通过。
