# GitNexus 使用与本仓 Docker 差异

本仓绑定 `exchange-platform`，容器仓库 `/workspace`，宿主使用 `gitnexus-docker` wrapper 或已配置的 HTTP MCP。此文件只补部署、适用条件与退化；query/context/impact等操作流程复用已有 GitNexus 专用 Skills。

## 核验与选择

- 涉及陌生代码认知/修改时，先核验 MCP 是否暴露及索引仓库、提交、新鲜度/runner/不完整原因；同窗口未变不在每个阶段重复探测。
- MCP未暴露或不可用可用Docker CLI；不可用事实照实记录，不把工具调用缺失当已核验。能否安全继续由源码、正式设计和实际验证证据决定。
- 图用于定位/依赖时按需query/context；修改公共接口、共享服务、关键业务或重构前做必要impact。跨模块路径确有问题时追踪，不机械对所有任务调用所有工具。
- 代码变更后用detect_changes辅助核对影响，并以Git清单含未跟踪文件、真实调用及测试补核。文档-only任务不要求detect_changes、PDG或业务回归；读取代码不等于修改符号，不触发修改前impact。

## 索引与隔离

- 通用Skill中的 `node .gitnexus/run.cjs ...`、`npx gitnexus` 等宿主命令改用Docker wrapper；不得直接在宿主安装/运行另一套CLI。
- stale不等于业务代码已变。先用Git比较索引提交到HEAD/工作区的相关源码；仅Markdown漂移时可注明限制继续。相关源码变化或图不完整且需要当前图时再考虑刷新；图误连靠源码补核，反复重建不能证明语义正确。
- 只有一个索引writer，不能与另一分析并行重建。不覆盖AGENTS/Skills；需要刷新时遵循GIT-008的index-only/PDG适用规则，不因普通文档变化重建完整图。
- 索引、进程、缓存是派生环境，不入Git。不得绕过执行审批；被拒动作记未执行，不改工具重试来规避。

## 证据边界

图可能遗漏/误连Spring注入、HTTP、动态路由/Registry、SQL、跨语言字段和数据时点；空图不能证明不存在，current不能证明调用语义准确，critical/low也不是最终业务风险结论。完整限制见 [ISSUE-018](../development/ISSUES.md)。异常用实际源码/契约及必要运行证据补核；保留测试失败和未验证项，保护凭据/敏感配置，不复制全量工具JSON到各层文档。
