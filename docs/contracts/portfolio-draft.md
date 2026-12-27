# 独立自定义组合草稿（D1 G2）

首次使用TASK-P-02-001。与[主档契约](portfolio-master.md)共用稳定组合身份、ApiResponse及version；资源前缀 `/api/v1/research/portfolios/{id}/draft`。仅当前可编辑草稿（含已发布组合的下一次配置副本），不是生效配置、账户持仓或净值。

| 方法 / 后缀 | 输入 | 返回与副作用 |
| --- | --- | --- |
| GET 空后缀 | id | PortfolioDraftView；归档可读，无写入 |
| PUT 空后缀 | version≥1、members数组（0～500项） | 原子替换全部成员/顺序/权重，主档version加1；空数组表示清空 |
| POST /equal-weight | version≥1、memberCount 1～500 | 按当前编辑顺序使用的精确百分数字符串数组，仅预览，不修改存储或version |
| POST /validate | version≥1 | 已保存草稿完整校验；成功返回PortfolioDraftView，不写入、不发布；失败保留原草稿 |

PUT每项为 `assetType: STOCK|INDEX`、完整 `assetCode`（1～64字符）、`weightPercent`（0～100，最多12位有效小数）。前端以十进制字符串传输；后端BigDecimal接收，不经double。数组位置是唯一排序来源，不接收客户端名称/成员id/orderIndex。

PortfolioDraftView字段：version、members、totalWeightPercent、cashWeightPercent、validForSubmission、validationErrors。members每项含assetType、assetCode、服务端解析的assetName、weightPercent字符串、连续0起orderIndex。所有百分数响应为精确字符串；cashWeightPercent仅股票可用，指数及未确定类别为null。GET/PUT的validForSubmission只表示当前草稿结构和合计规则满足，不承诺之后的主数据仍有效；POST /validate重新读取主数据。未来实际发布/生效必须再次复核。

规则及单位：

- 新增成员在编辑副本中默认0，零权重身份保留；同一草稿不能混合股票和指数，同类型+完整编码不得重复。
- 复用主档类别限定；未限定时由首成员推导计算属性，保留主档assetTypes空集合。已有成员时不能直接替换成另一类别，须先显式保存空草稿；首次发布后另由fixedAssetType永久限制，清空也不能换类。主档类型修改亦不得与现存成员冲突。
- 服务端经A已发布查询精确匹配唯一身份及名称，按Asia/Shanghai当日检查股票listDate/delistDate或指数launchDate/endDate；端点日可用，缺省日期不附加限制。不增加市场、行业、集中度、准入/排除约束。
- 单项/合计超过100%、负数、缺失或超精度拒绝，不静默截断或归一。指数合计不足100%可保存，但提交前须至少1成员且恰好100%；股票余量自动为现金，类别已声明或永久固定为STOCK时允许空成员全现金配置，未知类别的空配置不可提交。现金不新增成员/主数据，也不单独持久化。
- 等权按100/count向下取12位小数，最后一项吸收尾差；3项为33.333333333333、33.333333333333、33.333333333334。返回后只改本地副本，必须显式保存。
- MySQL `weight_ratio DECIMAL(15,14)`保存归一比例0～1：输入百分数精确除100一次，回读精确乘100一次。例50.123456789012%保存为0.50123456789012；展示不回写舍入值。

保存/复制/删除与主档编辑/归档共用同一主档行锁、事务和version。身份与规则校验完成后才删除旧成员；任何插入/更新失败回滚整组。非空复制重新解析身份并创建新主档/新成员身份，比例及顺序保留，源不变；失败不留半个副本。DRAFT删除同时删除草稿成员，失败回滚；归档保留成员且拒绝保存/等权/提交校验。

错误沿主档契约：40001业务输入/身份/权重、40401不存在、40902陈旧版本、40903生命周期拒绝、50301已发布主数据不可用；Bean Validation沿公共4001/4002。客户端失败保留输入，不自动重试覆盖或将冲突解释为成功。单独校验/等权是版本快照的只读判断，不预留未来写入权。

G3已提供[生效/待生效/配置历史及发布后权限](portfolio-configuration.md)；G4已接[原快照](portfolio-valuation.md)的当前权重/现金与偏离，均与草稿分离。快照成员按assetCode匹配，配置权重取快照当日冻结值；新增未估值成员显示不可用，不用当前草稿比例计算历史偏离；数据日期与原历史独立展示。

D7/G1：STRATEGY独立组合没有手工草稿，读取、保存、提交前校验、等权及复制均由服务端拒绝（40903）；类别/参数由固定S版本继承。前端详情显示固定原配置并隐藏手工编辑器。策略采用后的只读配置属于G2，账户派生属于G4；见[主档契约](portfolio-master.md#d7-g1固定策略关联)。
