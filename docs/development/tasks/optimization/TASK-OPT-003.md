# TASK-OPT-003 策略页面优化

状态：DONE（本次优化实施与自检范围）；模式：实施与自检；起始基线：master@ce8fd97；授权：2026-12-31用户确认按前述分析修改代码、优化布局并逐条回填结果。不含独立审查、全域集成或业务验收，不提交/推送。保护起始用户修改 `frontend/src/types/strategyRuntime.ts`。

## 1. 策略配置页面

url: /strategies
component: /@/views/strategy/StrategyPage.vue

### 1.1 新建策略草稿

“新建策略”按钮
compnent: StrategyDraftEditor.vue

（1）在列表页面中的“新建策略”采用轻量的弹窗形式，点击后弹出一个小的编辑器，用户可以快速填写策略编码、名称、说明、投资风格、投资方法、四阶段组合/完整模板选择等基本信息，并保存，此时是不可用状态。

修改与结果：新建采用660px上限轻量弹窗，仅维护身份和构建模式，成功后进入独立草稿页。Java创建（含当前草稿/历史复制）默认INACTIVE；未选择模板使用null槽位保存并返回待配置诊断，明确启用前不能发布。原表/JSON复用，无迁移或默认模板注入。

（2）不再在该轻量弹窗中设置“策略配置部分”、“决策周期”内容，具体的配置部分在策略草稿的详情页面中进行。

修改与结果：创建弹窗不渲染模板、参数、决策周期或授权区，也不加载模板目录；详情页按固定构建模式提供模板及版本选择、投资逻辑和周期配置。窄屏弹窗内部滚动，不超出视口。

（3）对于必填项，需要在弹窗中进行标识（比如红色星号上角标），对于编码类的必填项，需要根据校验的格式在输入框placeholder中进行提示。

修改与结果：编码、名称、构建模式均有红星；编码placeholder说明小写字母开头、允许字符及64位上限，提交前执行Element Plus表单校验；标签检查数量、长度及重复，服务端原严格校验保留。

### 1.2 策略列表检索表单项

在策略列表页面中，当前提供关键词、状态、配置方式、风格标签、方法标签、模板编码的筛选方式，（1）删除“模板编码”的筛选项，同步调整服务端中对该属性的筛选逻辑；（2）调整这些筛选项的布局，当前过于紧凑，在保持一行的情况下，适当增强间距以及调整不同筛选项的宽度，保证在不同分辨率下的显示效果。

（1）修改与结果：删除控件、前端筛选模型/URL输出/API类型、Controller/Service参数、格式校验和JSON_SEARCH查询分支；旧URL中的templateCode不再发至查询，旧服务端请求参数无筛选效果，模板固定引用本身保留。隔离HTTP验证不存在的templateCode不影响结果。

（2）修改与结果：剩余五项保持单行，关键词220px基准、其余120px基准，20px间距并按剩余宽度伸展；窄容器仅筛选区横向滚动，保留控件可读宽度。列表突出名称/说明、配置进度和修订，桌面/窄屏Chrome断言通过。


### 1.3 策略草稿页面

url: /strategies/draft
component: /@/views/strategy/StrategyDraftPage.vue

（1）策略配置部分，根据“新建策略”时选择的四阶段组合/完整模板，自动生成对应的配置区域，在新建时选择的四阶段/完整模板后不可再修改；

修改与结果：详情按持久化模式生成四阶段或完整模板区，不再显示模式切换；前端状态与服务端锁内均拒绝普通编辑变更模式。模板code/version仍可显式选择。为兼容旧系统允许切换模式的历史，只有服务端读取固定历史raw的restoreDraft受信入口可恢复历史模式，HTTP不能传入绕过开关；保留expectedRevision保护。

（2）对于四阶段的策略配置，将4个阶段的配置区域以tab的形式展示，通过选择不同的tab来切换不同阶段的配置内容。

修改与结果：标的选择、择时、仓位管理、退出风控分别为Tab；完整模式只展示完整模板区。Tab切换保留原始编辑值，显示当前待补齐计数，保存时自动定位首个已填非法参数所在阶段。主配置与周期/授权侧栏形成工作区，窄屏顺序重排。

（3）在参数填写部分，对于必填项，需要在输入框上进行标识并校验（比如红色星号上角标），删除那些不必要的提示信息，减少用户的视觉干扰，当前提示内容过多（该条适用于各个级别的参数）。

修改与结果：递归组件在所有层级显示必填红星，保存时按类型、长度、枚举及精确范围展示路径级错误；缺必填仍可暂存，已填非法值阻止提交，最终完整校验仍归服务端。移除常驻编码/类型/长说明，说明进入Tooltip、固定引用进入折叠区。小数范围用十进制文本/BigInt比较，不经浮点取整。

（4）在参数填写部分，当前是通过单选框“填写”来添加可编辑的参数，点击“填写后”展示参数编辑区域。现在需要调整，1）删除该“填写”单选，将参数编辑区域默认展示，只是在不填写的情况下，对该参数的默认值进行提示（字体应该是灰色不可编辑）；2）现有的“添加条目”按钮调整为一个“+”（Element Plus）的按钮，功能不变，“删除条目”按钮调整为垃圾桶图标（Element Plus），功能不变，尽可能与参数填写组件位于同一行，可以适当调整填写组件的宽度来进行适用；

1）修改与结果：删除“填写”勾选，所有参数编辑区默认展开；标量默认值仅用灰色placeholder、结构默认值用只读灰色文本提示，渲染不写入草稿。提供恢复默认/取消设置；布尔使用可清除的是/否选项，整数保持空态，小数保持字符串。首次编辑默认容器复制完整默认内容；删除最后一项保留显式[]，恢复默认才移除原值。Node覆盖0/false/空串/空列表、非空默认容器及嵌套缺失。

2）修改与结果：增删使用Element Plus Plus/Delete圆形图标按钮并附title/aria-label；删除按钮与条目同行，嵌套对象标量按宽度分列，复杂对象/列表保留完整行。按原声明限制最大数量，实际非法空列表等继续校验；添加不自动伪造0/false/首个枚举值。

（5）发布与版本历史部分内容，以drawer的形式在右侧展示，将“发布版本”按钮和“历史版本”按钮放在策略标题的同一行右侧

修改与结果：标题右侧提供两个入口，发布表单、版本列表、原版本查看/比较/复查/恢复均在右侧Drawer内，窄屏最大100vw。未保存或停用时发布不可提交，明确提示保存/启用；提交绑定已保存revision，并复核确认期间的修订。Drawer操作与保存互斥，异步响应按身份隔离，关闭不重置主编辑区。

## 2. 有效实施计划与风险

1. 沿用S-01/03身份、JSON草稿及固定模板，支持未选择引用的null槽位；新建及复制默认INACTIVE。空引用可保存、不可发布；已选引用仍严格检查。无新表、不改固定制品或Runner。
2. 普通编辑锁定构建模式；历史恢复沿受信入口明确允许恢复原模式，保留旧跨模式历史兼容，不向HTTP开放绕过参数。
3. 分离轻量创建/详情配置，四阶段Tab、递归表单默认展开、图标增删和右侧发布/历史Drawer；维持原值与默认值、未保存与已保存修订隔离。缺必填允许保存，已填非法值阻止保存。
4. 删除模板编码筛选全链路，兼容旧URL与返回导航；桌面一行，窄屏局部横向滚动。P/B列表消费者保留原响应。
5. 验证：既有Node状态/历史测试、参数原值语义用例、Java身份/草稿规则及定向发布用例、真实Chrome桩接口布局/交互、前端构建。数据未就绪及历史恢复/修订冲突为核心风险；外部依赖集成只在隔离夹具条件满足时执行，不以mock替代真实集成结论。

影响范围：前端策略列表、创建/详情、递归参数及发布历史；Java身份创建/复制、草稿校验/普通编辑、列表检索和版本发布/恢复。兼容扩展既有JSON草稿及S-01/03契约，不新增表/迁移；P/B仍消费原列表响应和已发布固定版本，Runner、算法及固定制品不改。默认停用会影响原来创建后直接发布的调用方，既有内置及自定义发布测试夹具均改为显式启用；其他调用方也必须遵守该状态门槛。

GitNexus MCP已核验绑定exchange-platform（容器/workspace）。实施前索引25904a4落后HEAD一个提交且含incremental-in-progress；类图异常扩散、Vue符号缺失，使用源码/契约补核。影响核对覆盖StrategyController/IdentityService、VersionService恢复/复制、制品清理JSON扫描及P/B列表消费者。最终单writer `gitnexus-docker analyze --index-only --pdg`成功，对齐ce8fd97，schema4/runner=current、incompleteReasons=[]，75,882节点/177,708边/1,336流程，graph/FTS可用，vector不可用；超大集成文件及流程预算截断仍有限制。最终`detect_changes --scope all`返回28文件/152符号/36流程、critical（含用户既有修改及管理文档），其中同名方法及动态调用仍须源码补核；新增strategyParameters.ts另由Git未跟踪清单确认。最终status显示7项漂移，仅为浏览器/测试夹具及收尾文档，生产源码已入图，不为这些漂移重复重建。证据`/tmp/opt3-index.log`、`/tmp/opt3-index-status-final.json`、`/tmp/opt3-changes-final.txt`（CLI文本）。


<a id="verification"></a>
## 3. 验证与边界

- Java模块定向：`StrategyIdentityServiceTest,StrategyDraftRulesTest,StrategyDeclarationRulesTest`共53项通过（4项身份＋6项草稿＋43项声明），失败/错误/跳过均0；命令日志`/tmp/opt3-java.log`。
- Node本次身份/参数11项及历史3项通过，日志`/tmp/opt3-identity-selected.log`、`/tmp/opt3-history-detailed.log`；最终`node --test`历史文件级1通过，直接执行细项3通过。测试均在既有受跟踪文件扩展，无忽略新增测试遗留。
- 隔离真实HTTP/SQL/FastAPI：`lightweightPendingDraftModeLockAndPublicationGates`、`strategyFourStagesFiltersEventsAndStrictRequests`、`strategyConcurrentRevisionCopyIsolationAndAtomicRollback`、`publicationFreezesDependenciesHistoryCopiesAndInvalidation`四项通过；动态端口/临时MySQL、Redis、M/A查询切片及Python，未连接业务库。含并发修订、注入异常回滚、原版本及复制/恢复。日志`/tmp/opt3-integration.log`；夹具`/tmp/s02-integration-9002963564277391172`。
- Chrome桩接口路由/布局：`node frontend/tests/strategy-draft-layout.browser.cjs`通过；1430px桌面和590px窄屏、固定200px侧栏、轻量创建/停用、原值及修订、抽屉发布/恢复、过期详情及失败保留均覆盖。截图`/tmp/strategy-draft-{list,detail,narrow-list,narrow-detail,create,stage-tabs}.png`，日志`/tmp/opt3-browser.log`。额外弹窗边界断言初败，修复Teleport根高度后通过。
- 前端生产构建通过，日志`/tmp/opt3-build.log`；现有Sass/v-deep及包体积提示不冒报为类型或业务验收。
- 既有非本次范围失败：完整`strategy-identity.test.cjs`内接入导航用例`same-generation admission navigates to its fixed identity and refreshes the list`期望uploaded，实际initial。HEAD原测试及未改的StrategyImplementationPage同样复现（源码admitted原有导航被注释），证据`/tmp/opt3-baseline-admission.log`；本次不改实现接入行为，不声称整文件全绿；后续归属[ISSUE-032](../../ISSUES.md)。
- 真实网关Chrome：`browserLoadsStrategyPageAndReadsDraftThroughGateway`通过（1方法，0失败/错误/跳过），Chrome→Vite→生产Gateway→research/Python→隔离SQL；涵盖空草稿、四阶段/完整模板选择、原始false及默认不落库、周期/修改修订、复制停用、重载原ID、Drawer发布/原版本/复查/恢复。日志`/tmp/opt3-real-browser.log`。前期多次模板可见性超时、一次143中断，以及后续发布确认超时均保留为失败/未完成：Element Plus鼠标进入守卫及路由切换后的命中检查缺失，发布按钮又匹配到同名标题入口；修正CDP完整鼠标事件、命中检查及抽屉内定位后通过，未放宽断言或超时。旧夹具失败日志保留于`/tmp/s02-integration-{2782562060627240569,10426021802388273794,14872741732689948089}/s03-browser.log`。
- 自定义来源真实HTTP/SQL/OS检查：`threeSourcesCreateFixedTemplatesAndStagePublication`、`customActualParametersAreIsolatedAndPublishedVersionsStayFixed`两项通过，0失败/错误/跳过；补验UPLOAD/DEVELOPMENT固定模板、显式启用、四阶段发布、0/false/精确小数默认冻结、非法实际参数拒绝和升级不改旧版。日志`/tmp/opt3-custom-integration.log`。
- 自定义来源既有Chrome用例同步适配轻量创建→详情配置→显式启用→Drawer发布，`browserRegistersAndReloadsOriginalThroughGateway`通过（1方法，0失败/错误/跳过）；保留实际文件上传/原文件下载摘要、固定模板选择、0/false/小数默认冻结及SQL版本对账。接入后沿已有列表“详情”进入，不据此宣称自动跳转已修复；日志`/tmp/opt3-custom-browser.log`，夹具`/tmp/s04-integration-10457099644888408820`。未执行独立task-review、全S域或供应商来源覆盖验收。


执行环境：2026-12-31（Asia/Shanghai），master@ce8fd97及本工作区；现有Node、Maven离线依赖、MySQL/Redis，Python为`/home/deyam/anaconda3/envs/py311/bin/python`，Chrome为`/opt/google/chrome/chrome`。全部集成使用夹具临时库/动态端口，不连接业务库，不安装新依赖。

可复验命令：Java在`backend/`执行`mvn -o -B -ntp -pl invest-research/invest-research-server -am -Dtest='<选择器>' -Dsurefire.failIfNoSpecifiedTests=false test`，选择器分别为：

- `StrategyIdentityServiceTest,StrategyDraftRulesTest,StrategyDeclarationRulesTest`
- `StrategyTemplateIntegrationTest#lightweightPendingDraftModeLockAndPublicationGates+strategyFourStagesFiltersEventsAndStrictRequests+strategyConcurrentRevisionCopyIsolationAndAtomicRollback+publicationFreezesDependenciesHistoryCopiesAndInvalidation`
- `StrategyTemplateIntegrationTest#browserLoadsStrategyPageAndReadsDraftThroughGateway`
- `StrategyImplementationIntegrationTest#threeSourcesCreateFixedTemplatesAndStagePublication+customActualParametersAreIsolatedAndPublishedVersionsStayFixed`
- `StrategyImplementationIntegrationTest#browserRegistersAndReloadsOriginalThroughGateway`

Node在仓库根运行：`node --test-name-pattern='late detail|failed save|late save|late catalog|changing mode|persisted construction|missing, explicit|nested required|untouched default|default lists|clearing boolean' frontend/tests/strategy-identity.test.cjs`、`node frontend/tests/strategy-history.test.cjs`、`node frontend/tests/strategy-draft-layout.browser.cjs`；构建在`frontend/`运行`npm run build`；差异检查为`git diff --check`。本次生产Vue/TS文件Prettier检查通过；两份浏览器脚本在最终通过后仅以现有Prettier格式化，并用`node --check`校验语法，不重跑不受影响的服务集成。已通过项退出码均0；不将文件级1通过计为多个场景。

<a id="handoff"></a>
## 4. 交接检查点

本任务逐项目标、布局改造及适用自检已完成，无活动开发任务。Java规则53项、内置HTTP/SQL4项、自定义HTTP/OS2项、两条真实网关Chrome链、桩接口Chrome布局和Node身份/参数11项/历史3项及前端构建通过；独立审查、全S域和业务验收未执行，不能外推。既有完整身份测试失败沿ISSUE-032后续确认，不阻塞本次已证范围，不自动修复或启动其他任务。

实际基线仍为master@ce8fd9775b0acdc594ff7afc72ccef6bf75cb656；源码、受跟踪测试、契约/知识和状态文档保留未暂存/未提交/未推送，新增`frontend/src/views/strategy/strategyParameters.ts`未跟踪但未被忽略，需随实现保留；用户既有`frontend/src/types/strategyRuntime.ts`八处unknown→any差异保持，未纳入本次修改。集成夹具、前端服务器/Chrome及构建均已结束。后续若授权审查，以本工作区及第3节证据为输入，先核对用户修改和索引测试/Markdown漂移；不自动提交。
