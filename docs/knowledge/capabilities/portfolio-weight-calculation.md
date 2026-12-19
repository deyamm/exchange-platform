# 投资权重与硬约束计算

<a id="cap-13"></a>
## CAP-13：纯权重与硬约束

2026-12-19新增实际能力，首次使用为[TASK-P-03-001 / D1-G3](../../development/tasks/P/TASK-P-03-001.md)。在P-03中有界交付，未建立独立投资计算平台或提前开发策略/交易功能。

| 项目 | 当前事实 |
|---|---|
| 归属/入口 | Python `app.service.investment.portfolio_weights.calculate_weights`；模型`app.schemas.portfolio_weights` |
| 实际使用方 | P-03手工预览：PortfolioWeightAdapter → DataServiceClient → manual_preview → 纯内核；真实HTTP已验证 |
| 能力边界 | 五种分配方式及范围/仓位/单股/行业/只数/现金硬约束；只处理显式输入，不读写业务状态 |
| 输入 | 完整STOCK身份集合及选择、显式exposure、分配依据、实际SW1行业、G2含义的配置限制 |
| 输出 | 冻结完整理论结果/规范化输入/逐项检查、精确分子分母、18位权重及现金；SUCCESS/INVALID_INPUT/CONSTRAINT_FAILED/PRECISION_FAILED |
| 数值 | Decimal输入、精确有理运算、18位最大余数表示；完整身份升序裁决；精确值及输出均零容差约束校验 |
| 无效/缺失 | 不补零、不猜行业、不调整上限、不增股或裁剪，不将部分失败输出作为有效目标 |
| 验证 | 28项独立计算及协议unittest、既有表达式20项回归通过；无新增外部依赖或旧实际调用方 |
| 后续首接 | D1-G4首接已交付，见[构建契约](../../contracts/portfolio-build.md)；D1-G7真实评分/市值；后续S/B复用计算，不共享持久业务状态 |

精确字段及例外见[唯一详细契约](../../contracts/portfolio-weight-calculation.md)，调用方只接受SUCCESS。输入源真实性、行业发布/历史有效性、数据观察时点、持久配置版本及目标确认由所属编排层保证。当前能力不包含HTTP适配、Runner、优化器、金额/费用/交易数量、持仓核算或绩效。

复用判断：G2身份/比例/约束语义直接复用；现有Pydantic/unittest工具直接复用；CAP-05纯计算及缺失语义参考，不把A表达式内核变成投资权重服务；原float/占位绩效/页面排行不符合本任务口径。未来业务可直接调用此纯入口或在既有跨语言链适配，无需复制算法。

实现及测试链接见[P-03知识](../modules/P/P-03.md)，[G3证据](../../acceptance/TASK-P-03-001.md)仅为纯计算；[G4证据](../../acceptance/TASK-P-03-002.md)补足手工真实集成，仍非全模块/阶段独立验收。
