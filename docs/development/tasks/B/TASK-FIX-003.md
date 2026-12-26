# TASK-FIX-003 B-01固定版本详情与翻页请求隔离修复

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-FIX-003 / FIX / **PLANNED，未启动** |
| 阶段 / 归属 | D6/G1；B回测执行管理 / B-01回测任务管理 |
| 建档授权 | 2026-12-26用户授权TASK-REV-009收尾时给出下一建议并生成TASK；仅建档，不含本修复实施或G2启动授权 |
| 来源 / 原任务 | [REV-009发现R1](../integration/TASK-REV-009.md#findings)、ISSUE-029；[TASK-B-01-001](TASK-B-01-001.md#handoff)保留REVIEW，等待修复及独立复验 |
| 建档基线 | `master@bad574dd03a3556f62599f9d7e295e67d4811882`加REV-009审查回归及交接文档；启动时重新核对Git和CURRENT，不覆盖这些成果 |
| 修改边界 | 获授权后仅修复B配置页面请求生命周期及必要测试/知识；不改后端配置/清理契约，不扩到启动/执行、H账户或D6/G2～G6；无暂存/提交/推送或生产启用授权 |

## 2. 原因、目标及范围

`BacktestTaskPage.vue`的版本分页`loadVersions`和所选固定版本详情`selectVersion`共享`versionEpoch`。慢详情未完成时翻页递增同一世代，之后原详情被当作过期丢弃。返回原页后`form.version`仍为原值、该版本仍在选项中，但`selectedVersion=null`，检查/保存按钮禁用；Element Plus对相同modelValue不再发change，重新点击同一选项无效，必须换其他版本/策略才能恢复。

目标：仅翻版本列表页不应取消当前固定版本详情；切换策略、版本或卸载必须继续拒绝真正过期响应。不得把任一页首项当默认版本，不自动使用latest，不放宽“详情已加载后才能检查/保存”的条件。

| 本次交付 | 非范围及后续 |
| --- | --- |
| 隔离分页和详情请求世代，捕获并核对策略ID/明确版本；同步正确的loading、失败及卸载生命周期 | 不修改业务请求字段、精确金额、同key不确定重试或原任务只读语义 |
| 将REV-009新增确定性失败回归修到通过，补必要交叉/过期场景及真实控件交互 | 不用删除/跳过回归、盲目启用按钮或静默换版本规避 |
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

尚未实施、未运行本任务测试、没有本任务通过结论。修复前证据主存[REV-009](../integration/TASK-REV-009.md#verification)；不能将本次建档当作缺陷已解决。

<a id="handoff"></a>
## 6. 启动检查点

- 仅PLANNED，不享有活动写入权；等待本任务明确实施授权。CURRENT保留REV-009收尾指针。
- 第一动作：按project-start核验Git、CURRENT、ISSUE-029及失败回归，再沿上述有效计划实施。
- 保护REV-009新增Java最终gate测试、Node失败回归及全部知识/管理文档；不reset/stash/clean或顺手提交。
- 后续业务建议仍是D6/G2 B-03历史账户适配，但本次未为其生成任务或启动；先解除G1的已知审查问题。
