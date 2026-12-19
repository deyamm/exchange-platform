# 研究组合手工预览与确认契约

2026-12-19，TASK-P-03-002 / D1-G4；Java research拥有业务状态，Python只提供受控行业适配与[CAP-13纯计算](portfolio-weight-calculation.md)。沿用[主档](portfolio-master.md)、[当前资产配置](portfolio-asset-allocation.md)、ApiResponse及网关research前缀。

## 1. 手工预览

`POST /api/v1/research/portfolios/{id}/build-previews`

```json
{
  "allocationRevision": 1,
  "mode": "EQUAL",
  "exposure": "0.8",
  "selected": [
    {"targetType": "STOCK", "code": "000001.SZ"},
    {"targetType": "STOCK", "code": "000002.SZ"},
    {"targetType": "STOCK", "code": "000003.SZ"},
    {"targetType": "STOCK", "code": "000004.SZ"}
  ]
}
```

仅ABSOLUTE、RELATIVE、EQUAL。绝对/相对模式各股票显式提交非负十进制字符串`basis`；等权不填写。股票总仓位0～1、最多8位小数；basis最多20位整数和18位小数。绝对输入不归一化，最终合计必须等于exposure。最多100000项；重复、越界、缺失、全零及所有硬约束由纯内核统一判定。浏览器不能注入范围、约束、行业或目标，未支持字段明确HTTP400拒绝。后续评分/市值真实输入留G7。

必须存在启用RESEARCH主档及已保存配置。allocationRevision使用配置GET顶层revision，不能使用configuration.revision（后者保留原保存请求CAS）或不可变配置版本ID。Java以已保存配置重新解析**当前完整范围**，不采用浏览器或保存时旧成员；将全部范围、约束和选择编译为Python协议。预览不更新currentConfigVersion/currentTargetId/targetGeneration。

响应`PortfolioBuildPreviewView`：previewId、portfolioId、allocationRevision、masterRevision、baseTargetGeneration、createdAt、expiresAt、resolvedScope和calculation。calculation包含完整`result`及`industryEvidence`；result逐字段沿用纯计算契约，包括全部目标、现金、精确分子分母、行业合计及逐项检查。失败保留可计算结果及原因，只有SUCCESS能确认。Java检查算法版本、状态、规范化输入配对、目标身份/行业及成功检查凭据；不再次分配权重。

`GET .../build-previews/{previewId}`读取本组合原预览，停用后可读，不重新取数。预览ID由服务端UUID生成，不能跨组合读取。不新增完整当前/历史目标列表或详情接口，留G5。

## 2. 真实Python和行业

既有DataServiceClient新增`POST /api/v1/investment/portfolio-weights/manual`，沿用task-handler.base-url和Feign装配。Java下发所有比例/依据为十进制字符串、只数为整数。Python ManualPreviewRequest拒绝行业字段及后续模式；`manual_preview.preview_manual`在纯内核外复用BasicDataRepo现有批量三级成分及SW层级读取。

只接受完全相同的带后缀股票代码，不采用旧展示读取的无后缀别名。按所选股票实际成员行最新日期解析，未来/空/非法日期、最新多行、非SW/未发布L3、缺失或歧义L2/L1父级均不给默认归属。完整三级→二级→一级已发布SW链才能返回`{publisherCode:"SW",level:1,code}`。每个正权重股票必须有实际归属，行业缺失不绕过maxIndustryWeight；零权重可没有行业。BOARD范围或股票名称不能作为归属。

industryEvidence保留来源表、Asia/Shanghai resolvedAt、每股票状态、实际成员行及父级链。SQL Decimal证据保留字符串。该来源为现有当前态成分的最新观测，**不具有历史时点可见性**，不适用于回测历史归属。范围和行业分别记录观察时间，不承诺跨库全局同一快照。全现金/空选择不查询行业行；来源读取异常HTTP503，Java映射明确失败，不能产生预览或目标成功。

## 3. 确认、并发与不可变身份

`POST .../build-previews/{previewId}/confirm`无业务请求体，只引用服务端已存输入/结果。预览默认900秒有效，配置`portfolio.build.preview-ttl-seconds`允许1～86400秒；业务时间Asia/Shanghai、持久及首次响应都使用微秒精度，与DATETIME(6)一致。

| 身份/记录 | 生命周期 |
|---|---|
| portfolio.revision | 主档编辑/启停CAS，独立于目标提交 |
| portfolio_asset_allocation.revision | 可编辑当前配置CAS，不是版本ID |
| portfolio_build_preview.id | 一次冻结输入/结果、主档/配置/目标基线及有效期 |
| portfolio_asset_config_version.id | 确认新增的不可变资产配置和当次完整范围证据 |
| portfolio_build_config_version.id | 确认新增的不可变手工配置、完整算法输入结果和实际行业证据 |
| portfolio_target_snapshot.id/generation | 确认新增的完整理论目标、现金、检查、原主档及两类配置版本引用；同组合generation递增 |
| portfolio.current_config_version/current_target_id | 当前已确认版本/目标引用，初始null；目标世代初始0 |

所有新版本和目标仅INSERT/SELECT，没有同号更新/删除业务入口。不同表ID即使数值相同也不是同一身份。原配置提交CAS保留在JSON中；真实来源修订由关联预览allocationRevision确定。

READ_COMMITTED本地事务先锁所属portfolio行，与配置保存、启停/编辑及其他目标确认串行。加锁SELECT显式清除MyBatis会话缓存且不使用查询缓存，保证锁后配置复核看到远程计算期间的最新提交。持锁后先查该preview原确认记录：存在即返回原回执，允许过期、停用或后续世代变化后重试，不重置当前目标。首次确认必须仍启用、未过期、SUCCESS，且主档revision、配置revision、目标generation均等于预览冻结基线。成功在同一事务内新增两类版本及目标，再推进当前引用；任一步异常全部回滚。唯一preview目标/同组合generation、所属复合外键与数据库行锁共同保护多实例并发，不依赖进程锁或Redis。

确认回执：targetId、previewId、portfolioId、assetConfigVersion、buildConfigVersion、generation、confirmedAt。同预览重试和并发返回逐字段相同回执；同基线不同预览竞争只有一个能确认，其余返回44901。计算服务没有远程写副作用，不宣称跨服务事务。

## 4. 错误及界限

| code | 含义 |
|---|---|
| 4001 / HTTP400 | 格式、类型、字段或未支持属性 |
| 44004 / 44023 | 主档不存在 / 非启用研究模式 |
| 44503等G2错误 | 当前完整范围或静态配置验证失败 |
| 44601 | 尚未保存资产配置 |
| 44602 | 首次确认时预览已过期 |
| 44603 | Python调用或行业来源不可用 |
| 44604 | 计算协议/输入配对或持久证据无法读写 |
| 44605 | 非SUCCESS预览不能确认 |
| 44606 | 本组合预览不存在 |
| 44901 | 主档、配置或目标基线变化，须重新预览 |

业务错误沿用HTTP200且code非0；数据库等未捕获失败沿用HTTP500/5001，不伪造成功。没有新增多用户对象授权或内部服务身份验证，沿用个人部署的既有边界，ISSUE-010仍OPEN。没有S/H关联、实际持仓、交易、收益、评分/市值取数或完整目标查看能力。
