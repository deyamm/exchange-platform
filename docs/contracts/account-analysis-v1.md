# P 账户组合分析

ACCOUNT组合消费H的日终账务事实，不建立另一套成员、现金或净值账。分析直接选择日期，不要求先保存H收益报告。接口按服务器个人归属和DAILY账户校验，不允许历史账户进入日常组合。

前缀 `/api/v1/research/portfolios/{ACCOUNT:id}/account-analysis`。

| 方法与路径 | 请求及行为 |
| --- | --- |
| GET 根路径 | fromDate、toDate；直接查询，不保存报告，id为空 |
| POST 根路径 | fromDate、toDate、eventId；保存报告，同事件同区间返回同一报告 |
| GET `/results` | 已保存报告摘要，pageNo从1起，pageSize最大100 |
| GET `/results/{reportId}` | 回看固定结果，不取行情、不重新计算 |

H的DailyAccountAnalysisFactsService按日期组织收益输入、结果、快照及实际投资资金归属，P只消费所属服务投影。Python复核H收益与快照，保持schemaVersion=1、calculationVersion=account-analysis-v1。金额与比率使用Decimal文本，输入、输出各8MiB上限，不新增兼容分支。

收益、回撤及风险样本均包含首日，基准使用首日前交易日。结构取终点同一日终总资产和持仓，当前资金不与过去市值混合。行业缺少历史证据时列为未分类。

实际标的贡献（元）为期末市值减期初市值，再加期间成交及权益净现金。期初取首日前收持仓，真实建段时取建段资金；事件、费用差和退出标的都包含首日。费用已经包含于成交净现金，不再扣第二次；分红属于标的价值转移，不重复增加收益。贡献合计与H区间投资盈亏核对，差额公开。

保存结果复用research_portfolio_performance，保存日期、事件身份和完整分析结果，不再以H收益报告ID作为分析前置条件。历史查看保持保存当时的数值与诊断。页面保留结构、表现、分析历史Tab，仅调整日期选择、查询和保存操作。

页面保存时提交expectedResult，仅用于核对。服务端重新读取事实并计算；若结果变化则返回40901并要求重新查询，不保存页面提交的数值。相同eventId成功后的重试直接返回已保存报告。
