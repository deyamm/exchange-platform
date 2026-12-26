# S-04 strategy-custom-v1 受限检查与开发资源

本协议是[TASK-S-04-002](../development/tasks/S/TASK-S-04-002.md)的G1交付要求；旧[BUILTIN静态检查](strategy-implementation-v1.md)协议与原版本不变。G1候选检查不是实现登记、S-02业务模板或S-05正式事件。[TASK-REV-005](../development/tasks/integration/TASK-REV-005.md#findings)发现的服务死亡回收与严格JSON缺陷由[TASK-FIX-001](../development/tasks/S/TASK-FIX-001.md)修复，开发自检与后续独立安全复验分开记录，不能从协议描述推导安全验收通过。

## 调用与身份

个人受控部署默认关闭。Java配置 `strategy.check.enabled` / `strategy.check.key`，Python配置 `STRATEGY_CHECK_ENABLED=true` / `STRATEGY_CHECK_KEY`；专用检查密钥32～128字节经 `X-Strategy-Check-Key` 两端验证。不把全站token、客户端owner或内网端口当授权；不在配置/日志存真实密钥，部署方通过环境注入并限制服务端口，外部访问须使用可信TLS/个人回环边界。执行单元不继承密钥或服务环境。这是单一受控操作能力，不是多租户IAM。

- `POST /api/v1/research/strategy-implementations/candidate-checks`：Java请求严格五字段 `{implementationCode, version, sourceBase64, expectedDigest, values}`，身份编码/三段版本固定，单文件UTF-8 Python字节≤131072，摘要为原字节SHA-256，整个请求≤196608字节。无路径、module、entry、网络位置、环境、数据绑定或限额字段。
- Java为每次请求生成32位hex `checkId`，内部加 `schemaVersion:1`，由 `StrategyCandidateClient` 传到相同Python URI。该客户端独立1秒连接/12秒读取上限，无重定向，避免修改旧BUILTIN调用超时。
- Python在执行器之前有界读取原始UTF-8 JSON，拒绝任意嵌套重复键（含转义同名键）、非标准NaN/Infinity、未知信封字段/错误类型；`schemaVersion`必须为JSON整数1，true、1.0及可转换字符串均拒绝。非法协议422、请求超限413，响应不回显候选内容。
- `GET .../candidate-checks/{checkId}`：在Java直接读原检查摘要，不调用Python、不执行候选。
- `GET .../development-resources/{kind}`：kind仅 `SELECTION/TIMING/POSITION/EXIT_RISK/COMPLETE`；原Python单文件下载，框架 `strategy-custom-v1`、声明 `strategy-declaration-v1`、SDK `1.0.0`、Python `3.11.15`。同一专用权限，无在线编辑/依赖安装/任意宿主资源下载。

## 固定开发与检查契约

候选通过 `STRATEGY_DECLARATION` 声明与既有声明相同字段集合；source仅 `CANDIDATE`，validator仅 `isolated-python-v1`，不能借此把旧静态调用升级为受信来源。kind为单阶段STAGE或COMPLETE，stage/输入输出协议沿既有规则；不增加自由流程。运行依赖精确为Python3.11.15，只有标准库和固定SDK，不从服务site-packages动态加载包。声明版本不匹配、未知字段、非法默认、依赖环及阶段/协议错配均拒绝。

固定同步函数，不允许变参或缺省形参：

| 函数 | 语义 |
| --- | --- |
| `validate_parameters(parameters)` | 通用类型、递归默认、依赖校验由受信侧先做；此函数始终在隔离单元检查自定义跨参数关系，成功返回None，失败抛出异常 |
| `initialize(context, parameters)` | 返回本次独立JSON对象状态；不持有业务状态或服务凭据 |
| `on_event(context, parameters, state, sdk)` | 返回且只返回 `{output,state,evidence}`；context/parameters递归只读，state为本次局部状态 |
| `finish(context, state)` | 正常结束钩子返回None；失败/超限不依赖候选钩子回收，由OS负责 |

受信侧先在一个隔离单元提取声明和检查接口，再解析通用参数，在新隔离单元复核同一声明并运行以上生命周期。两次均绑定相同原字节；声明变动、输出多键/错形、NaN/float、非法资产及非精确权重都拒绝。主进程从不import/exec候选。异常文字、候选stdout/stderr及堆栈不传播到诊断。

| kind | output精确结构 |
| --- | --- |
| SELECTION | `{candidates:[assetCode,...]}`；样例资产内唯一 |
| TIMING | `{entryAllowed:boolean}` |
| POSITION | `{weights:{assetCode:decimalText,...}}` |
| EXIT_RISK | `{exitAssets:[assetCode,...], buyAllowed:boolean}` |
| COMPLETE | `{weights:{assetCode:decimalText,...}, cashWeight:decimalText}`；证券+现金合计1 |

权重为[0,1]精确十进制文本、最多18位小数、证券合计≤1。COMPLETE不额外注入阶段投资限制。状态/证据只允许有界JSON：深度≤8、对象≤64项、列表≤1000项、字符串≤2000字符、安全整数；失败不提交状态、决策或资产。

## 只读样例SDK

G1固定逻辑时间 `2026-12-24T18:00:00`、HISTORICAL_BACKTEST样例环境；EXIT_RISK阶段使用同名事件，其余为DECISION。样例只有 `000001.SZ` close=`10`、`600000.SH` close=`20`，空实际持仓及现金权重1，明确 `sample:true`。声明不支持该环境/事件或所需数据不在样例能力内时拒绝，不能把其他来源标为已覆盖。

候选试运行的`SDK.read(asset, field, as_of)`只支持这些样例资产、close字段、精确逻辑时间和最多64次读取；未知/未来/越量均拒绝。仅把预先授权且有界的数据行放入执行单元，无回调SQL/网络/文件接口；SDK计数属于API契约，实际安全边界是输入数据已收敛和OS隔离。正式事件的数据字段及范围沿[Runner G3契约](strategy-runner-v1.md#d5-custom)，不使用候选close样例冒充真实行情。

## OS边界与固定profile

`bwrap-check-v1` 复用现有Linux Bubblewrap 0.4.0、libseccomp和Python环境，不引入容器控制接口。全user/pid/net/ipc/uts namespace、capabilities全drop；解释器/标准库/系统动态库、worker/SDK及候选均只读，site-packages被空只读挂载遮蔽。只映射null/urandom及本namespace proc，无业务目录、home、/run、宿主控制socket或网络。环境仅保留固定LANG。候选经sealed memfd→只读内存挂载，无宿主源码暂存文件；service将FD交给监护后立即关闭，监护仅传给bwrap并关闭自身副本。

worker在加载候选前设置hard rlimits、no_new_privs和不可放宽seccomp；禁止派生进程/线程、额外exec、namespace、mount、ptrace、跨进程内存、内核管理、socket及io_uring等。只允许单计算进程；文件写入配额0。共享uid不授予宿主文件/网络权限；非可移植的宿主能力缺失必须拒绝。

| 限额 | 固定值 |
| --- | --- |
| 源码 / 请求输入 | 128KiB / 192KiB |
| 每隔离单元stdout+stderr | 合计64KiB，运行中selector限流，不无界communicate |
| CPU / 墙钟 | 每单元2秒 / 5秒，两次检查各自受限 |
| 地址空间 / 文件描述符 | 256MiB / 32 |
| 候选进程 / 临时文件写 / core | 1 / 0 / 0 |
| 同宿主同执行uid并发 | 1，进程内信号量+受控目录flock，无无限等待队列 |

每次调用创建受信`strategy_runtime/guardian.py`短生命周期监护，独立session、空业务环境，不导入候选。监护先启用Linux subreaper，再启动bwrap；服务独占存活管道写端，正常结束/超时/取消关闭写端，服务SIGKILL由内核关闭。EOF在监护启动前后都有效，触发kill/wait直属及收养后代，覆盖bwrap准备namespace时的窗口；不能只依赖`--die-with-parent`。监护保留同一flock直到全部后代回收，禁止服务用SIGKILL提前杀监护；独立6秒watchdog用于服务未完成交换时兜底，候选单元仍受原5秒墙钟限制。subreaper/namespace/seccomp/runtime缺失均拒绝，不降级执行。

监护只增加受信回收进程，不增加候选进程额度、常驻服务或控制权限。内存限制是候选单进程地址空间硬限制，procfs给出采样树RSS而非精确系统峰值；不宣称cgroup/VM隔离、内核漏洞防护或共享恶意租户生产验收。

## 观测与存储

Python返回 `schemaVersion/checkerVersion/checkId/implementationCode/version/digest/status/declaration/environment/diagnostics/usage`；成功另含临时 `effectiveParameters/sampleResult` 供Java独立复核。environment记录profile、worker/SDK/launcher/**guardian**/解释器/bwrap/seccomp的组合digest、Python/SDK版本和限额；usage记录每单元耗时、输出量和采样RSS。新增guardian改变当次环境摘要，不覆盖历史观测身份。status仅PASSED/FAILED，诊断有界固定信息，不含源代码/异常/路径/密钥。

Java重新核对身份、摘要、协议、固定限额/依赖、声明、通用参数及阶段/完整输出，拒绝损坏或冒报结果。只白名单保存原检查摘要到V17 `research_strategy_candidate_check`；不保存候选源码/样例状态/参数值，不混入旧版本检查表，不写实现/模板/策略/资产。远程调用失败也生成新的失败观测，绝不借旧PASSED放行；GET原记录不重算。

部署默认关闭；ISSUE-025/026已由[TASK-FIX-001](../development/tasks/S/TASK-FIX-001.md)修复，并经[TASK-REV-006](../development/tasks/integration/TASK-REV-006.md#verification)在`befcf22`独立复验PASSED，解除本组等待条件。该结论只适用于G1候选检查及明示profile/环境，不自动启用接口。G2接入、G3Runner、G4清理和G5完整出口不由本协议自动完成。

## D5/G3事件首用

正式Runner复用同一`run_candidate`、worker/SDK、Bubblewrap及guardian，不新增隔离设施。worker兼容受信内部`operation=event`：固定声明和实际参数核对后，priorState为空时initialize，否则沿用该路径/阶段的原JSON状态，再执行on_event；源码加载及业务校验仍在相同OS限额内。候选declare/trial协议、样例及双次检查结论不改变。FIX-002为正式事件独立选择`bwrap-event-v1`（完整UTF-8信封8MiB），候选仍为`bwrap-check-v1`（192KiB），CPU/内存/输出/并发等共享约束不增加。worker从JSON解析开始安装同一OS限制。调用、预算、取消及新2.1.1/旧2.1.0准入主存[Runner](strategy-runner-v1.md#d5-custom)，ISSUE-027已由[REV-008](../development/tasks/integration/TASK-REV-008.md#verdict)在明示profile/环境独立复验关闭；候选检查通过本身仍不能证明正式完整范围可用，G4/G5及部署结论另计。
