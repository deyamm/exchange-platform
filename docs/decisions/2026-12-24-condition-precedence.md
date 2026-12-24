# 混合条件按AND优先于OR合并

2026-12-24（Asia/Shanghai），用户在授权TASK-S-03-002时明确确认：“混合AND/OR正式顺序按照实现的优化级为准，即先AND再OR，A设计文档中的对应内容未修改。”本决定将该确认应用于A现有条件组及S发布复用，修正A概要§6.5.3的顺序左合并文字，不改变既有计算算法。

组内保持条件排列及连接符位置，先合并连续AND段，再对各段OR；组间沿groupOperator。TRUE/FALSE/UNKNOWN三态规则保持。反例`A OR B AND C`在A=TRUE、B=C=FALSE时结果为TRUE。

旧配置不迁移、不重写连接符，不重新计算旧持久结果；既有执行已按此优先级，维持原义。S新版本固定`AND_BEFORE_OR_V1`；S的connector表示与前项关系，转换为A的nextOperator时向前一项写入。其他条件协议或未来求值语义变化必须另行明确，不静默套用本决定。

验证及ISSUE-010关闭依据主存[TASK-S-03-002](../development/tasks/S/TASK-S-03-002.md#verification)；声明/保存/编译回归与实际策略运行分开，D3不建设Runner。
