# TASK-FIX-003 B-01固定版本详情与翻页请求隔离修复

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-FIX-003 / FIX / **DONE；REV-010独立复验PASSED** |
| 阶段 / 归属 | D6/G1；B回测执行管理 / B-01回测任务管理 |
| 建档及实施授权 | 2026-12-26用户明确授权按AGENTS.md执行TASK-FIX-003、task-development及task-closeout；不含独立审查自动启动、G2或生产启用授权 |
| 来源 / 原任务 | [REV-009发现R1](../integration/TASK-REV-009.md#findings)、ISSUE-029；[TASK-B-01-001](TASK-B-01-001.md#handoff)保留REVIEW，等待修复及独立复验 |
| 实施基线 | `master@6ef8398052f675248f6ebd42dae9289a04e72983`；REV-009审查成果及失败回归均已提交，起始工作区干净 |
| 修改边界 | 获授权后仅修复B配置页面请求生命周期及必要测试/知识；不改后端配置/清理契约，不扩到启动/执行、H账户或D6/G2～G6；无暂存/提交/推送或生产启用授权 |

## 2. 原因、目标及范围

`BacktestTaskPage.vue`的版本分页`loadVersions`和所选固定版本详情`selectVersion`共享`versionEpoch`。慢详情未完成时翻页递增同一世代，之后原详情被当作过期丢弃。返回原页后`form.version`仍为原值、该版本仍在选项中，但`selectedVersion=null`，检查/保存按钮禁用；Element Plus对相同modelValue不再发change，重新点击同一选项无效，必须换其他版本/策略才能恢复。

目标：仅翻版本列表页不应取消当前固定版本详情；切换策略、版本或卸载必须继续拒绝真正过期响应。不得把任一页首项当默认版本，不自动使用latest，不放宽“详情已加载后才能检查/保存”的条件。

| 本次交付 | 非范围及后续 |
| --- | --- |
| 隔离分页和详情请求世代，捕获并核对策略ID/明确版本；同步正确的loading、失败及卸载生命周期 | 不修改业务请求字段、精确金额、同key不确定重试或原任务只读语义 |
| 将REV-009新增确定性失败回归修到通过，补交叉/过期响应场景；真实控件交互留独立复验 | 不用删除/跳过回归、盲目启用按钮或静默换版本规避 |
| 更新B-01知识/STATUS/ISSUES及交接；对R1做串行独立复验 | 本任务完成不自动意味着原任务/G1审查通过；B-01及D6整体仍未完成 |

## 3. 依据、复用与影响面

沿用[D6计划G1](../../plans/TASK-KNW-008.md#groups)、[B配置契约](../../../contracts/backtest-task-v1.md)、投资需求V1.0 §10.3.1.1.1/4及[FE-005](../../../standards/frontend.md#fe-005)、FE-007/009、API-009、TEST-005/009/010。已存在`identityEpoch/listEpoch/detailEpoch/checkEpoch/formEpoch`及active标志，直接复用同一页面机制；不引入全局store、通用请求框架或新依赖。

预计仅业务页面`frontend/src/views/backtest/BacktestTaskPage.vue`、已有`frontend/tests/backtest-task.test.cjs`及必要browser用例变化。后端、数据库和Python没有已知修复必要。启动时核验GitNexus/MCP及实际源码；图对Vue/动态回调和Java方法有遗漏，必须以源码和状态/控件验证补核。

## 4. 有效实施计划与验收

1. 重核R1及现有回归。根目录`node frontend/tests/backtest-task.test.cjs`当前应为5项中4过1失败，第5项actual=null、expected为明确1.0.0原snapshot；这就是修复前证据，不把API桩当真实集成。
2. 仅调整版本分页/详情各自世代及身份检查；策略切换使旧列表/详情同时失效，版本切换使旧详情失效；卸载后不更新。分页不改变`form.version/requestKey`或已选原snapshot。
3. 在现有Node框架补齐慢详情→翻下一页→返回、旧列表与新详情交错、连续切版本、切策略及卸载场景；验证loading最终结束、检查/保存可用且提交原明确版本。
4. 沿现有Chrome/Vite工具验证实际Element Plus选择及分页控件，在至少21个隔离发布版本下复现并修复；网络延迟夹具与真实后端配置链分列。复用`StrategyTemplateIntegrationTest#b01Browser*`配置链，不连接业务库或新增供应商来源。
5. 跑B页面全5项及新增场景、必要共享S前端回归和Vite构建。仅前端变化无需机械重跑完整Java/S/H套件；若后端或契约出现实际修改则补对应影响和回归。修复后串行独立审阅R1与复验，再解除原任务等待条件。

通过条件：R1确定性用例通过、真实控件行为恢复、旧响应隔离和原资金/key/原ID读取不退化，新增测试未削弱；没有未处理阻塞发现。完成后原任务须引用独立复验结论才能DONE，不以本FIX自行宣布整个D6通过。

## 5. 实施与验证记录

2026-12-26实际实施：版本分页列表与固定详情改用独立`versionListEpoch`/`versionDetailEpoch`；分页响应按策略身份校验，详情响应同时核对策略ID、明确版本和详情世代。策略切换使待返回详情失效；卸载继续由页面active标志丢弃响应。原配置、requestKey、按钮所需selectedVersion条件均未放宽。

复用判断：沿用页面局部世代与active机制，无新依赖/store/通用请求框架；没有业务API、后端契约、数据库或Python变化。GitNexus query/context定位到`loadVersions`及其`selectStrategy`调用；索引为`bad574d`，HEAD比其新1个文档提交，相关页面源码自索引后未变。impact返回UNKNOWN/0，上游调用文本与本页调用由源码复核；改后detect_changes报告2个页面符号、0个流程、low，图结果不代替实际交叉场景。

<a id="verification"></a>
### 实施验证（2026-12-26）

| 范围 | 命令/cwd | 结果及边界 |
| --- | --- | --- |
| B页面逻辑 | 仓库根：`node frontend/tests/backtest-task.test.cjs` | 退出0，6项通过、失败/错误/跳过0；含原R1慢详情翻页、版本/策略切换及分页结束loading。VM+API桩，证明前端状态逻辑，不代表真实控件/后端集成。 |
| 共享S前端回归 | 仓库根：`node --test frontend/tests/strategy-cleanup.test.cjs frontend/tests/strategy-history.test.cjs frontend/tests/strategy-runtime.test.cjs` | 退出0，3个测试文件通过（Node按文件报告；不折算业务子用例数）。 |
| 生产构建 | cwd `frontend`：`npm run build -- --outDir /tmp/fix003-frontend-dist` | 退出0；既有`::v-deep`弃用告警及空lodash chunk提示保留。构建不是类型全检或业务验收。 |
| 静态自检/图 | 仓库根：`git diff --check`、MCP query/context/impact/detect_changes | diff检查通过；detect_changes 2符号/0流程/low。索引落后纯文档提交，源码及测试人工补核。 |
| 真实控件与依赖链 | Chrome/Vite/Gateway/隔离SQL竞态场景 | 本窗口未执行。REV-009既有真实单版本配置闭环只证明配置链，不覆盖21个版本翻页竞态；API桩结果不冒充浏览器复验。 |

以上为实施窗口的历史自检证据，当时未执行独立复验。2026-12-26后续[TASK-REV-010](../integration/TASK-REV-010.md#verification)已真实发布21个不同快照版本，完成Chrome/Gateway/SQL四种交错及Node9项/共享S三文件复验，结论PASSED；ISSUE-029 CLOSED，本FIX及原G1任务按限定范围DONE，B-01及D6仍未整体完成。未改正式契约/ROADMAP/计划，无暂存/提交/推送授权；FIX代码已在06093d5提交，REV-010新增测试/文档仍未提交。

<a id="handoff"></a>
## 6. 收尾与交接检查点

- 本任务状态DONE；独立复验[TASK-REV-010](../integration/TASK-REV-010.md#verdict)已PASSED，真实多版本翻页、迟到响应、原固定提交和必要回归通过，无需恢复本修复。
- 原[TASK-B-01-001](TASK-B-01-001.md)G1等待已解除并收尾DONE；下一建议[TASK-B-03-001](TASK-B-03-001.md#handoff)仅PLANNED建档，G2不自动启动，B-01/D6仍未完成。
- 最新基线`master@06093d5eb1f5718f6a86d398df34d2410a45cb3e`已包含FIX实现/测试；后续REV-010测试及收尾文档未提交、暂存为空，详见[交接](../integration/TASK-REV-010.md#handoff)。不reset/stash/clean或覆盖；无本FIX遗留进程。
