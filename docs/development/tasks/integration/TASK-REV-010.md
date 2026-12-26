# TASK-REV-010 D6/G1版本分页竞态修复独立复验

## 1. 基本信息与授权

| 字段 | 内容 |
| --- | --- |
| 编号 / 类型 / 状态 | TASK-REV-010 / REVIEW / **PLANNED，已建档未启动** |
| 阶段 / 对象 | D6/G1；[TASK-FIX-003](../B/TASK-FIX-003.md)修复及B-01 G1等待条件 |
| 建档依据 | 用户要求TASK-FIX-003收尾时提出下一项建议并生成TASK；仅建档，不含本独立复验执行授权 |
| 实施任务 / 问题 | [TASK-FIX-003](../B/TASK-FIX-003.md#handoff)、ISSUE-029；原[TASK-B-01-001](../B/TASK-B-01-001.md#handoff)保持REVIEW |
| 建档基线 | `master@6ef8398052f675248f6ebd42dae9289a04e72983`加FIX-003实施/测试/知识/管理工作区；启动时核验实际HEAD与保护成果 |
| 独立性及边界 | 新串行复验窗口须独立核对代码/回归与控件行为；默认不改业务代码、不暂存提交推送、不生产启用、不启动G2～G6 |

## 2. 复验目标及范围

确认慢固定版本详情请求期间，用户通过真实Element Plus版本分页后，所选策略/版本与原snapshot仍保留，详情响应到达后检查/保存恢复可用且请求继续提交原明确版本。继续确认切换版本、策略及卸载后真正过期详情被丢弃，旧分页响应不能覆盖新策略/页的列表与loading状态。

不复审D6其他功能组、不把既有单版本Chrome配置链视为竞态复验，也不因该修复宣告B-01或D6完成。

## 3. 依据及通过条件

依据[D6计划G1](../../plans/TASK-KNW-008.md#groups)、[B配置契约](../../../contracts/backtest-task-v1.md)、[FE-005](../../../standards/frontend.md#fe-005)、[TEST-001/005/007/009/010](../../../standards/testing.md)、[REV-009 R1](TASK-REV-009.md#findings)及[TASK-FIX-003](../B/TASK-FIX-003.md#verification)。

通过条件：独立确认代码按列表/详情分别失效且以策略/版本身份防串扰；真实Chrome/Element Plus有至少21个隔离发布版本可操作分页，并人为延迟原所选版本详情覆盖“翻页→原详情完成”的顺序；selectedVersion原snapshot不丢、检查/保存状态恢复且不自动选页首项/latest；交叉过期场景通过；重新执行B页面Node用例与必要共享S回归。将API桩、浏览器控件和真实Gateway/隔离SQL证据分开记账。若无法构造真实多版本场景，记录具体环境限制并不得关闭ISSUE-029或放行原G1。

## 4. 复验计划

1. project-start核对CURRENT、Git、FIX-003工作区、ISSUE-029及原G1等待条件；保护所有未提交产出。
2. 独立审阅`BacktestTaskPage.vue`与Node回归，重跑`node frontend/tests/backtest-task.test.cjs`，确认原R1断言保留且策略/版本切换、分页次序及loading边界有效。
3. 用现有Chrome/Vite浏览器工具配合隔离后端/网络延迟控制，在至少21个固定发布版本下复现真实控件交错；验证原明确版本保持、按钮解禁和保存请求原版本。控制/延迟夹具必须单列，不能替代真实Gateway配置链既有证据。
4. 对实际变化执行必要前端共享回归/构建或复用可适用既有真实配置集成；不机械重跑与页面本地修复无关的全量Java/Python套件。
5. 独立给出PASSED/CONDITIONAL/FAILED；仅在发现通过条件满足后关闭ISSUE-029，解除TASK-B-01-001的G1等待并按实际授权收尾；否则保留发现和修复检查点。

## 5. 结果与恢复检查点

尚未执行。本任务仅建档PLANNED，未占用活动写入权；详细范围及验收以本文件为准。执行后记录命令/cwd/环境、真实版本数量、交错时序、浏览器断言、失败/跳过及未覆盖边界，并更新STATUS/CURRENT/ISSUES。

<a id="handoff"></a>
### 当前交接

- 建议下一步为本独立复验；用户要求不自动启动，等待明确授权。
- 当前代码/测试及文档改动均未提交；先核对Git后再复验，禁止覆盖或清理现有成果。
- 当前没有为本任务启动的浏览器、网关、测试或索引writer进程。
- ISSUE-029为RESOLVED待验证；没有独立复验通过前，原G1不放行，B-01/D6保持未完成。
