# 组合纯权重计算契约

2026-12-19，TASK-P-03-001 / D1-G3。依据投资需求V1.0 §10.1.3、12.2与技术设计 §10.1。协议/算法版本均为`portfolio-weights-v1`。这是Python纯函数协议，不是已发布HTTP接口或确认目标。

## 1. 入口与边界

`app.service.investment.portfolio_weights.calculate_weights(payload)`接受dict或`WeightRequest`，返回`WeightResult`。模型位于`app/schemas/portfolio_weights.py`；JSON使用camelCase，Python也接受snake_case。所有层级拒绝未知字段。输入/输出为冻结模型及tuple；不改调用者对象，不读时钟、数据库、缓存、网络或P/S/H业务状态。

本次不新增FastAPI路由、Java DTO/client、页面或持久化。G4首接真实Java→Python时再按该协议建立适配和真实集成；G7才提供真实同口径评分/市值依据。此入口不会验证发布主数据、历史成员或数值来源真实性；可信调用方须提供同次完整允许集合、最终排除结果及实际行业，不能直接信浏览器自报范围/行业。

## 2. 输入

| 字段 | 语义 |
|---|---|
| protocolVersion | 必填`portfolio-weights-v1`，版本不匹配拒绝 |
| mode | ABSOLUTE / RELATIVE / EQUAL / SCORE / MARKET_CAP |
| exposure | 明确本次股票总仓位，以总资产为分母，0～1，最多8位小数 |
| allowedScope | 排除/适用准入后的完整STOCK身份集合；每项仅targetType=STOCK及code |
| selected | 本次选择的完整股票列表；targetType/code、basis、industry；不能重复或超出allowedScope，零权重也不能绕过范围 |
| constraints | assetTypes、stock、cash、maxSingleWeight、maxIndustryWeight、minHoldings、maxHoldings、minCashWeight；继承[G2字段含义](portfolio-asset-allocation.md)，不传revision/scope来源定义 |

code为大写完整身份（含点分后缀），不猜补市场；最终股票身份发布有效性由范围提供方保证。allowedScope/selected各最多100000项。assetTypes为不重复的STOCK/CASH非空集合；只数为0～100000严格整数，不接受布尔、小数或字符串。stock/cash各为target/min/max，目标必须在区间内，两个target合计1；目标表达意图，最终值按允许区间检查，不强制本次exposure等于配置target。绝对模式的实际权重总和则必须精确等于显式exposure。

所有比例字段0～1且最多8位小数；basis为有限非负十进制，最多38位系数，指数限制[-18,20]，不静默舍入。接受十进制字符串、整数或Python Decimal，拒绝float及bool；JSON应发送十进制字符串以避免绑定前失真。该内部入口比G2的Java数值JSON更严格，G4须显式映射，不可直接透传JSON浮点。

EQUAL的basis只能省略或null，计算时统一为1。其他方式每只必须有basis：绝对模式为占总资产的原始权重，相对模式为相对份额，评分为同口径非负评分，市值为同定义/单位/日期的非负市值。非空选择的依据合计必须大于0；单只0可保留并输出0，不计为持仓。G3只计算已给数值，未提供评分/市值数据适配或同口径取数验证。

industry为`{publisherCode:"SW",level:1,code:"801010.SI"}`等实际申万一级归属，level须整数1。每只正权重都必须提供；未知行业不得归入默认行业或免检，即使maxIndustryWeight=1仍需有归属。零权重可以缺行业。BOARD候选来源本身不等于任意股票的完整行业归属；G4须核验所需成员归属数据。

仅现金模式无需股票数据：stock区间为0、allowedScope/selected为空、min/maxHoldings为0、exposure=0、现金满足约束，五种mode均可返回现金1。股票允许上限大于0时范围不得为空。空选择且exposure>0拒绝；非空有效依据配合exposure=0得到零股票权重，按正权重只数和现金约束继续校验。

## 3. 数值与约束

ABSOLUTE使用原basis，不做归一化。其余方式使用`exposure × basis_i / sum(basis)`。输入以Decimal读取，再转标准库Fraction进行精确有理运算，消除重复小数与全局Decimal上下文的影响；不是引入优化器或修改分配公式。

先对精确结果检查：实际合计等于exposure、股票总额0～1、股票/现金允许区间、最低现金、单股上限、各实际行业权重之和上限及正权重持仓数量。未允许的类别区间须为0。所有比较容差为0；权重与现金合计1，不可透支、借入或负权重。无约束放宽、按上限裁剪、加股票或寻找可行解。

输出权重采用18位小数字符串。精确权重乘10^18后先取整数下界，再把为保持exposure总和所需的剩余最小单位依次给小数余数最大的股票；余数相同按完整编码升序。这仅确定有限表示，不根据约束改变分配顺序。每只输出与精确值相差小于1e-18；绝对输入最多18位小数，原值完整保留。现金由1-exposure精确取得，不接收独立自报现金。

再对输出值执行同套约束；精确正权重不能因精度变为0，输出行业合计也不能超限。量化后不满足即PRECISION_FAILED，不加容差或重新分配掩盖问题。例：6只等权股票、80%仓位、前3只属于同一行业且上限40%，编码排序使该行业可能获得2个余数单位，输出合计0.400000000000000001；即使精确值为40%，仍须拒绝该有限表示。后续业务需调整输入后重算。

展示百分比可另按两位小数显示，但不得把显示值送回约束/确认；评分90/80/70/60的显示为24/21.33/18.67/16%，精确值为6/25、16/75、14/75、4/25。

## 4. 输出与失败

| 字段/状态 | 含义 |
|---|---|
| algorithmVersion | 当前算法版本；不等于组合配置版本 |
| input | 合法模型的完整规范化输入；选择及范围按完整编码升序，不包含业务请求号/持久化状态 |
| targets | 全部已选择股票（含零权重）、basis、industry、weight，以及exactNumerator/exactDenominator |
| stockWeight / cashWeight | SUCCESS或PRECISION_FAILED时的18位输出；失败值不可作为有效目标 |
| exactStockWeight / exactCashWeight | 可计算结果的精确有理数字符串，如`4/5`及`1/5`；超额绝对输入可能得到负现金并失败，不裁为0 |
| industryWeights | 有正权重的行业及18位合计；由输出向量汇总 |
| checks | 每项rule/subject/passed/actual/expected；精确检查subject前缀exact，输出检查前缀output，所有冲突保留 |
| SUCCESS | 输入、精确值及有限输出均通过；仍未确认或持久化业务目标 |
| INVALID_INPUT | 格式、未知字段、范围/重复/配置结构、缺失/全零依据等无效；无部分目标。格式失败input=null；语义失败保留规范化input |
| CONSTRAINT_FAILED | 有完整精确公式结果但违反硬约束；targets的weight=null，只保留精确分子/分母；stockWeight/cashWeight=null，精确总仓位/现金和检查依据仍在 |
| PRECISION_FAILED | 精确检查通过，18位输出不满足正权重保留或硬约束；保留输出和完整依据供诊断 |

调用方只能消费status=SUCCESS作为有效计算；其余状态均不能确认。非法请求的Pydantic错误映射为INPUT_SCHEMA检查项，包含字段路径/错误类型，不回显原始异常对象。未捕获的程序异常不能包装成成功。此契约不承诺HTTP状态、ApiResponse包装、版本事务或幂等，适配时另行定义。

## 5. 验证边界

黄金算例、全部硬约束、精度/错误/确定性/并发及JSON绑定由`data-server/tests/test_portfolio_weights.py`验证。独立测试及限制见[TASK-P-03-001证据](../acceptance/TASK-P-03-001.md)。G4的真实Java/Python HTTP及预览确认事务、G7真实评分/市值输入、G8独立阶段验收均未由此纯函数验证替代。
