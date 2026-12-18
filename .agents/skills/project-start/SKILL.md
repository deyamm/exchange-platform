---

name: project-start
description: 用于新开发窗口启动、当前任务恢复、任务切换及专项审查开始，建立必要项目上下文并确认后续工作。
---

# Project Start

## 输入

* AGENTS.md
* docs/context/PROJECT.md
* docs/development/INDEX.md
* docs/development/CURRENT.md
* 当前任务文件及相关 STATUS、ISSUES 条目

## 执行步骤

1. 确认当前仓库、Git 分支、HEAD 及工作区状态，识别需要保护的已有修改。

2. 读取 CURRENT，确认当前活动任务、任务状态、检查点、阻塞及下一步工作。

3. 核验用户当前授权与活动任务是否一致。

4. 涉及代码工作时，核验 GitNexus 索引及 MCP 可用性。

5. 按任务需要加载相关业务、架构、依赖、模块知识、公共能力及开发规范。

6. 判断后续工作：

   * 新任务：进入 task-development 的分析及规划阶段。
   * 已有任务：恢复有效计划及检查点。
   * 独立审查：进入 task-review。
   * 专项知识维护：按授权核验实际成果并进入 task-closeout。

## 输出

简要说明：

* 当前任务及代码基线。
* 已有成果及工作区情况。
* 必要依赖及阻塞。
* GitNexus 可用情况。
* 下一步实际工作。

## 约束

默认只读。

不擅自启动新任务，不重复生成有效计划，不修改业务代码，不生成独立窗口日志。

存在任务冲突或可能覆盖已有成果时，先明确问题再继续。
