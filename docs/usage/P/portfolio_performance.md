# 不需要按照agents.md中的内容执行，分析PortfolioPerformance.vue页面的功能以及用法，需要…

> 不需要按照agents.md中的内容执行，分析PortfolioPerformance.vue页面的功能以及用法，需要包括前端的操作及操作的预期结果、形式、后端的调用过程以及最终读取的数据库实体数据等内容，最终内容需要用于业务用户操作各项功能和开发者读懂功能链路。
>
> User context
>
> Attachments:
> - PortfolioPerformance.vue: `./frontend/src/views/portfolio/PortfolioPerformance.vue`

<details><summary>5 previous messages</summary>

> 我会按页面实际代码梳理操作方式、展示结果和后端数据链路，并标明哪些行为有代码依据、哪些仍需运行验证。这次只做分析，不启动项目开发流程或修改任务状态。
>
> 我会使用 `gitnexus-exploring` 技能辅助追踪调用链，并以源码核对结果。当前 `PortfolioPerformance.vue` 有尚未提交的修改；本次会按工作区中的实际版本分析，保留已有修改。
>
> <details><summary>Called 5 tools</summary>
>
> MCP tool call
>
> gitnexus.list_repos
>
> ```json
> {}
> ```
>
> ```text
> {
>   "repositories": [
>     {
>       "name": "exchange-platform",
>       "path": "/workspace",
>       "indexedAt": "2026-12-29T11:13:23.190Z",
>       "lastCommit": "6010739f8aee0c7528f4d30bc32894ad4be19b1e",
>       "remoteUrl": "https://github.com/deyamm/exchange-platform",
>       "stats": {
>         "files": 1562,
>         "nodes": 74017,
>         "edges": 172965,
>         "communities": 625,
>         "processes": 1336,
>         "embeddings": 0
>       },
>       "staleness": {
>         "status": "behind",
>         "commitsBehind": 1,
>         "hint": "⚠️ Index is 1 commit behind HEAD. Run analyze tool to update."
>       },
>       "branch": "master",
>       "storagePath": "/workspace/.gitnexus",
>       "contentRetention": "full",
>       "sourceAvailable": true
>     }
>   ],
>   "pagination": {
>     "total": 1,
>     "limit": 50,
>     "offset": 0,
>     "returned": 1,
>     "hasMore": false
>   }
> }
>
> ---
> **Next:** READ gitnexus://repo/{name}/context for any repo above to get its overview and check staleness. If pagination.hasMore is true, call list_repos again with offset set to pagination.nextOffset to fetch the rest.
> ```
>
> MCP tool call
>
> gitnexus.list_mcp_resources
>
> ```json
> {
>   "server": "gitnexus"
> }
> ```
>
> ```text
> {"server":"gitnexus","resources":[{"server":"gitnexus","uri":"gitnexus://repos","name":"All Indexed Repositories","description":"List of all indexed repos with stats. Read this first to discover available repos.","mimeType":"text/yaml"},{"server":"gitnexus","uri":"gitnexus://setup","name":"GitNexus Setup Content","description":"Returns AGENTS.md content for all indexed repos. Useful for setup/onboarding.","mimeType":"text/markdown"}]}
> ```
>
> MCP tool call
>
> gitnexus.query
>
> ```json
> {
>   "search_query": "PortfolioPerformanceController PortfolioPerformanceServiceImpl analyze performance report",
>   "repo": "exchange-platform",
>   "limit": 5
> }
> ```
>
> ```text
> {
>   "processes": [
>     {
>       "id": "proc_1209_analyze",
>       "summary": "Analyze → BusinessException",
>       "priority": 0.044,
>       "symbol_count": 1,
>       "process_type": "cross_community",
>       "step_count": 4
>     },
>     {
>       "id": "proc_1215_analyze",
>       "summary": "Analyze → RandomString",
>       "priority": 0.044,
>       "symbol_count": 1,
>       "process_type": "cross_community",
>       "step_count": 4
>     },
>     {
>       "id": "proc_1234_analyze",
>       "summary": "Analyze → RandomLetters",
>       "priority": 0.044,
>       "symbol_count": 1,
>       "process_type": "cross_community",
>       "step_count": 5
>     },
>     {
>       "id": "proc_1300_analyze",
>       "summary": "Analyze → ApiResponse",
>       "priority": 0.044,
>       "symbol_count": 1,
>       "process_type": "cross_community",
>       "step_count": 3
>     },
>     {
>       "id": "proc_359_analyze",
>       "summary": "Analyze → Current",
>       "priority": 0.044,
>       "symbol_count": 1,
>       "process_type": "intra_community",
>       "step_count": 3
>     }
>   ],
>   "process_symbols": [
>     {
>       "id": "Method:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/controller/PortfolioStructureController.java:PortfolioStructureController.analyze#7",
>       "name": "analyze",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/controller/PortfolioStructureController.java",
>       "startLine": 28,
>       "endLine": 37,
>       "module": "Impl",
>       "process_id": "proc_1209_analyze",
>       "step_index": 1
>     }
>   ],
>   "definitions": [
>     {
>       "id": "Class:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/controller/PortfolioPerformanceController.java:PortfolioPerformanceController",
>       "name": "PortfolioPerformanceController",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/controller/PortfolioPerformanceController.java",
>       "startLine": 17,
>       "endLine": 70
>     },
>     {
>       "id": "Constructor:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/controller/PortfolioPerformanceController.java:PortfolioPerformanceController.PortfolioPerformanceController#2",
>       "name": "PortfolioPerformanceController",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/controller/PortfolioPerformanceController.java",
>       "startLine": 24,
>       "endLine": 28
>     },
>     {
>       "id": "File:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/controller/PortfolioPerformanceController.java",
>       "name": "PortfolioPerformanceController.java",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/controller/PortfolioPerformanceController.java"
>     },
>     {
>       "id": "Class:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceReportServiceImpl.java:PortfolioPerformanceReportServiceImpl",
>       "name": "PortfolioPerformanceReportServiceImpl",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceReportServiceImpl.java",
>       "startLine": 28,
>       "endLine": 121
>     },
>     {
>       "id": "Constructor:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceReportServiceImpl.java:PortfolioPerformanceReportServiceImpl.PortfolioPerformanceReportServiceImpl#5",
>       "name": "PortfolioPerformanceReportServiceImpl",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceReportServiceImpl.java",
>       "startLine": 37,
>       "endLine": 44
>     },
>     {
>       "id": "File:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceReportServiceImpl.java",
>       "name": "PortfolioPerformanceReportServiceImpl.java",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceReportServiceImpl.java"
>     },
>     {
>       "id": "Function:data-server/tests/test_portfolio_performance.py:analyze",
>       "name": "analyze",
>       "filePath": "data-server/tests/test_portfolio_performance.py",
>       "startLine": 35,
>       "endLine": 39,
>       "module": "Tests"
>     },
>     {
>       "id": "Method:data-server/tests/test_portfolio_performance.py:PortfolioPerformanceTest.test_old_revision_and_determinism#0",
>       "name": "test_old_revision_and_determinism",
>       "filePath": "data-server/tests/test_portfolio_performance.py",
>       "startLine": 197,
>       "endLine": 205,
>       "module": "Tests"
>     },
>     {
>       "id": "File:data-server/tests/test_portfolio_performance.py",
>       "name": "test_portfolio_performance.py",
>       "filePath": "data-server/tests/test_portfolio_performance.py"
>     },
>     {
>       "id": "Class:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl",
>       "name": "PortfolioPerformanceServiceImpl",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java",
>       "startLine": 45,
>       "endLine": 287
>     },
>     {
>       "id": "Constructor:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.PortfolioPerformanceServiceImpl#12",
>       "name": "PortfolioPerformanceServiceImpl",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java",
>       "startLine": 61,
>       "endLine": 80
>     },
>     {
>       "id": "File:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java",
>       "name": "PortfolioPerformanceServiceImpl.java",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>     },
>     {
>       "id": "Method:backend/invest-research/invest-research-server/src/test/java/com/exchange/platform/research/PortfolioApiIntegrationTest.java:PortfolioApiIntegrationTest.p06OriginalPerformanceAndSavedHistoryRemainImmutable#0",
>       "name": "p06OriginalPerformanceAndSavedHistoryRemainImmutable",
>       "filePath": "backend/invest-research/invest-research-server/src/test/java/com/exchange/platform/research/PortfolioApiIntegrationTest.java",
>       "startLine": 933,
>       "endLine": 976,
>       "module": "Research"
>     },
>     {
>       "id": "Method:backend/invest-research/invest-research-server/src/test/java/com/exchange/platform/research/PortfolioApiIntegrationTest.java:PortfolioApiIntegrationTest.p06BenchmarkBasisAndSavedEvidenceAreSeparateFromCurrentMarket#0",
>       "name": "p06BenchmarkBasisAndSavedEvidenceAreSeparateFromCurrentMarket",
>       "filePath": "backend/invest-research/invest-research-server/src/test/java/com/exchange/platform/research/PortfolioApiIntegrationTest.java",
>       "startLine": 979,
>       "endLine": 1006,
>       "module": "Research"
>     },
>     {
>       "id": "Method:backend/invest-research/invest-research-server/src/test/java/com/exchange/platform/research/PortfolioApiIntegrationTest.java:PortfolioApiIntegrationTest.h08ActualAnalysisPreservesLedgerFeesAndOriginalAfterRevision#0",
>       "name": "h08ActualAnalysisPreservesLedgerFeesAndOriginalAfterRevision",
>       "filePath": "backend/invest-research/invest-research-server/src/test/java/com/exchange/platform/research/PortfolioApiIntegrationTest.java",
>       "startLine": 2138,
>       "endLine": 2186,
>       "module": "Research"
>     },
>     {
>       "id": "Class:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/AccountPortfolioAnalysisServiceImpl.java:AccountPortfolioAnalysisServiceImpl",
>       "name": "AccountPortfolioAnalysisServiceImpl",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/AccountPortfolioAnalysisServiceImpl.java",
>       "startLine": 29,
>       "endLine": 182
>     },
>     {
>       "id": "Constructor:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/AccountPortfolioAnalysisServiceImpl.java:AccountPortfolioAnalysisServiceImpl.AccountPortfolioAnalysisServiceImpl#8",
>       "name": "AccountPortfolioAnalysisServiceImpl",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/AccountPortfolioAnalysisServiceImpl.java",
>       "startLine": 41,
>       "endLine": 53
>     },
>     {
>       "id": "File:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/AccountPortfolioAnalysisServiceImpl.java",
>       "name": "AccountPortfolioAnalysisServiceImpl.java",
>       "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/AccountPortfolioAnalysisServiceImpl.java"
>     },
>     {
>       "id": "Const:frontend/src/views/portfolio/AccountAnalysis.vue:report",
>       "name": "report",
>       "filePath": "frontend/src/views/portfolio/AccountAnalysis.vue",
>       "startLine": 240,
>       "endLine": 240
>     },
>     {
>       "id": "Function:frontend/src/views/portfolio/AccountAnalysis.vue:analyze",
>       "name": "analyze",
>       "filePath": "frontend/src/views/portfolio/AccountAnalysis.vue",
>       "startLine": 282,
>       "endLine": 305
>     }
>   ],
>   "timing": {
>     "vector": 4.1,
>     "bm25": 1165.1,
>     "merge": 0.3,
>     "symbol_lookup": 79.9,
>     "ranking": 0.2,
>     "formatting": 0.5,
>     "wall": 1247.8
>   },
>   "staleness": {
>     "status": "behind",
>     "commitsBehind": 1,
>     "hint": "⚠️ Index is 1 commit behind HEAD. Run analyze tool to update."
>   }
> }
>
> ---
> **Next:** To understand a specific symbol in depth, use context({name: "<symbol_name>", repo: "exchange-platform"}) to see categorized refs and process participation.
> ```
>
> MCP tool call
>
> gitnexus.read_mcp_resource
>
> ```json
> {
>   "server": "gitnexus",
>   "uri": "gitnexus://repo/exchange-platform/context"
> }
> ```
>
> ```text
> {"server":"gitnexus","uri":"gitnexus://repo/exchange-platform/context","contents":[{"uri":"gitnexus://repo/exchange-platform/context","mimeType":"text/yaml","text":"project: exchange-platform\n\nstaleness: \"⚠️ Index is 1 commit behind HEAD. Run analyze tool to update.\"\n\nindex:\n  commit: \"6010739f8aee0c7528f4d30bc32894ad4be19b1e\"\n  indexed_at: \"2026-12-29T11:13:23.190Z\"\n  storage_path: \"/workspace/.gitnexus\"\n  content_retention: \"full\"\n  source_available: true\n  runner_identity: {\"schemaVersion\":4,\"runtime\":{\"executablePath\":\"/usr/local/bin/node\",\"version\":\"v22.22.2\",\"platform\":\"linux\",\"architecture\":\"x64\",\"modulesAbi\":\"127\",\"libc\":\"glibc:2.36\"},\"cliVersion\":\"1.6.12\",\"invokedArtifact\":{\"path\":\"/app/gitnexus/dist/cli/index.js\",\"digest\":\"sha256:e2c96d62b26a1898e536457377f7b73c539b080c7e8c316869ffc6a790003eb4\"},\"build\":{\"kind\":\"distribution\",\"rootPath\":\"/app/gitnexus/dist\",\"canonicalization\":\"gitnexus-analyzer-build-v2\",\"digest\":\"sha256:262cf80deec8ff56ec019ac08406b7098bf40ae07756aa02ef8fa42720d3583e\"},\"dependencyRuntime\":{\"manifestPath\":\"/app/gitnexus/package.json\",\"lockfilePath\":null,\"canonicalization\":\"gitnexus-analyzer-dependency-runtime-v4\",\"packageCount\":269,\"artifactCount\":12696,\"digest\":\"sha256:7a5c81b97759d4e897f57e631bf86bd5c812f675e1900814cb9a6a849add3410\"}}\n  incomplete_reasons: []\n  spring_actuator: null\n  asyncapi_spec: null\n  runner_identity_schema_status: \"current\"\n\nstats:\n  files: 1562\n  symbols: 74017\n  processes: 1336\n\ntools_available:\n  - query: Process-grouped code intelligence (execution flows related to a concept)\n  - context: 360-degree symbol view (categorized refs, process participation)\n  - impact: Blast radius analysis (what breaks if you change a symbol)\n  - explain: Persisted taint findings — source→sink data flows with per-hop variables (requires analyze --pdg)\n  - detect_changes: Git-diff impact analysis (what do your changes affect)\n  - rename: Multi-file coordinated rename with confidence tags\n  - cypher: Raw graph queries\n  - list_repos: Discover all indexed repositories\n\nre_index: Run `npx gitnexus analyze --index-only` in terminal if data is stale (drop --index-only to also refresh AGENTS.md/CLAUDE.md and skills)\n\nresources_available:\n  - gitnexus://repos: All indexed repositories\n  - gitnexus://repo/exchange-platform/clusters: All functional areas\n  - gitnexus://repo/exchange-platform/processes: All execution flows\n  - gitnexus://repo/exchange-platform/cluster/{name}: Module details\n  - gitnexus://repo/exchange-platform/process/{name}: Process trace\n  - gitnexus://group/{name}/contracts: Group contract registry (optional ?type=&repo=&unmatchedOnly=)\n  - gitnexus://group/{name}/status: Group index / contract staleness — separates a repo absent from the registry (missing, not unresolvable) from one whose entry could not be read (unresolvable + unresolvableReason), and carries unreadableRepos as absent=never recorded / empty=measured none / populated=named"}]}
> ```
>
> MCP tool call
>
> gitnexus.context
>
> ```json
> {
>   "name": "PortfolioPerformanceServiceImpl",
>   "repo": "exchange-platform",
>   "include_content": false
> }
> ```
>
> ```text
> {
>   "status": "found",
>   "symbol": {
>     "uid": "Class:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl",
>     "name": "PortfolioPerformanceServiceImpl",
>     "kind": "Class",
>     "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java",
>     "startLine": 45,
>     "endLine": 287,
>     "bean": {
>       "framework": "spring",
>       "role": "service",
>       "annotation": "org.springframework.stereotype.Service"
>     }
>   },
>   "epistemic": "exact",
>   "incoming": {},
>   "outgoing": {
>     "has_method": [
>       {
>         "uid": "Constructor:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.PortfolioPerformanceServiceImpl#12",
>         "name": "PortfolioPerformanceServiceImpl",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Method:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.analyze#4",
>         "name": "analyze",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Method:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.benchmark#2",
>         "name": "benchmark",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Method:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.original#2",
>         "name": "original",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Method:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.owned#2",
>         "name": "owned",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Method:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.unavailable#1",
>         "name": "unavailable",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Method:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.verify#2",
>         "name": "verify",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Method:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.verifyMetrics#1",
>         "name": "verifyMetrics",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       }
>     ],
>     "implements": [
>       {
>         "uid": "Interface:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/PortfolioPerformanceService.java:PortfolioPerformanceService",
>         "name": "PortfolioPerformanceService",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/PortfolioPerformanceService.java"
>       }
>     ],
>     "has_property": [
>       {
>         "uid": "Property:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.calendar",
>         "name": "calendar",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Property:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.clock",
>         "name": "clock",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Property:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.configurationMembers",
>         "name": "configurationMembers",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Property:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.configurations",
>         "name": "configurations",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Property:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.json",
>         "name": "json",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Property:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.portfolios",
>         "name": "portfolios",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Property:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.prices",
>         "name": "prices",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Property:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.python",
>         "name": "python",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Property:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.reads",
>         "name": "reads",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Property:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.riskDaily",
>         "name": "riskDaily",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Property:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.riskId",
>         "name": "riskId",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       },
>       {
>         "uid": "Property:backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:PortfolioPerformanceServiceImpl.snapshots",
>         "name": "snapshots",
>         "filePath": "backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java"
>       }
>     ]
>   },
>   "processes": [],
>   "staleness": {
>     "status": "behind",
>     "commitsBehind": 1,
>     "hint": "⚠️ Index is 1 commit behind HEAD. Run analyze tool to update."
>   }
> }
>
> ---
> **Next:** If planning changes, use impact({target: "PortfolioPerformanceServiceImpl", direction: "upstream", repo: "exchange-platform"}) to check blast radius. To see execution flows, READ gitnexus://repo/exchange-platform/processes.
> ```
>
> </details>
>
> 已确认两个关键行为：“分析并保存”会重新计算并新增一份分析记录；“查看结果”直接读取已保存内容，不重新计算。该页分析的是独立组合的理论净值，区间收益包含起始日的正常收益，不能直接当作账户实际盈亏。接下来会继续核对指标口径、历史修订选择和底层数据来源。
>
> 核心数据来源已核对：净值和贡献取自历史估值快照及其冻结配置；交易日历读取 A 域已发布数据；可选基准通过 M 域的数据集映射读取指数日线。另有几项操作细节会写进说明：修改表单不会改变已展示结果；回看历史结果不会回填表单；“查看完整计算依据”实际展示的是当前页最多 50 天的贡献明细。
</details>

`PortfolioPerformance.vue` 是独立组合的“组合表现与收益贡献”页面：基于已生成的历史估值，分析收益、风险、基准差异和成分贡献，并支持保存分析结果、回看历史结果。

以下按**当前工作区代码**说明，覆盖业务操作和开发调用链。本次仅阅读源码、接口契约及已有测试，未修改仓库，未实际运行页面或查询数据库。

**一、页面入口与使用前提**

入口为：**独立组合 → 组合详情 → 组合表现**。详情路由为 `/portfolio/:id`。

该组件只在组合来源为 `INDEPENDENT` 时展示，支持股票或指数组合。账户来源组合使用另一套账户分析页面。

首次点击“组合表现”标签时，组件才创建，随后：

- 起止日期都默认使用最近估值日期；没有最近估值日期时，使用上海时区的当天日期。
- 自动加载“已保存分析结果”的第一页。
- 上方分析结果区域暂不展示，需点击“分析并保存”或从历史中“查看结果”。

为了得到完整分析，应先发布组合配置，并在“组合估值”标签中生成覆盖观察区间的交易日净值。必要时使用该标签中的“计算至所选日期”补齐估值。

对应源码：[详情页入口](./frontend/src/views/portfolio/PortfolioDetailPage.vue:163)、[组件初始化](./frontend/src/views/portfolio/PortfolioPerformance.vue:201)。

**二、业务用户的各项操作**

| 操作 | 使用方式 | 预期结果及展示形式 |
|---|---|---|
| 设置观察区间 | 分别选择起日、止日 | 只修改待提交条件；已经显示的分析结果继续保留 |
| 使用当前有效估值 | “截止估值记录ID”留空 | 分析区间内各交易日当前有效的估值修订 |
| 分析历史估值修订 | 输入指定的截止估值记录ID | 沿该记录的前序关系读取历史估值链；该记录必须属于当前组合，且交易日等于所选止日 |
| 分析并保存 | 点击同名按钮 | 出现加载遮罩；成功后展示分析区间、结果ID、指标、曲线、基准比较及贡献，同时刷新历史列表 |
| 查看计算口径 | 展开“计算口径与数据覆盖” | 展示区间前收起点、起点净值、前序记录ID、预期交易日数、样本数、缺失日期及无风险配置身份 |
| 查看净值走势 | 在主曲线上悬停、缩放或拖动底部滑块 | 查看组合净值、等权参考净值；图表支持图例切换和区间缩放 |
| 查看基准比较 | 阅读基准区域，有比较点时查看曲线 | 展示基准代码、状态、收益口径、共同日期、排除日期、双方收益及超额差值 |
| 查看成分贡献 | 阅读成分表及分类汇总 | 查看区间内各标的的收益贡献，包含已退出成员；行业和资产类别以文字汇总 |
| 查看每日依据 | 展开“每日净值、贡献与计算依据” | 展示每日估值身份、净值、回撤，以及每日净值变化、正常日贡献和归一价值差异 |
| 翻每日明细 | 使用每日表格下方分页 | 每页50天；两张每日表和下方JSON同步切换，不产生后端请求 |
| 查看完整计算依据 | 展开对应文字折叠区 | 展示**当前页最多50天**的贡献JSON，包括逐日成分价值、收益和贡献字段 |
| 刷新历史 | 点击“刷新历史” | 重新读取当前历史页，不重新计算分析 |
| 翻历史记录 | 使用历史表格分页 | 每页20份，从后端读取该页摘要 |
| 回看已保存分析 | 点击历史行中的“查看结果” | 用该份已保存分析替换上方结果，不重新计算、不新增记录 |

“截止估值记录ID”可以从“组合估值 → 查看计算依据”中获取，也可从已有分析的每日净值表中获取。

需要区分两种ID：

- **估值记录ID**：对应某日某次净值修订，通常以 `PSNP` 开头，用于选择历史估值链。
- **分析结果ID**：对应一次已保存分析，通常以 `PPERF` 开头，用于历史回看。

对应源码：[页面控件与展示](./frontend/src/views/portfolio/PortfolioPerformance.vue:1)、[每日明细与历史列表](./frontend/src/views/portfolio/PortfolioPerformance.vue:107)。

**三、如何理解分析结果**

**1．配置权重与等权参考**

指标表并排展示两套结果。

| 结果列 | 含义 |
|---|---|
| 按配置权重计算 | 使用原估值快照中的组合净值和日收益，反映历史配置及价值演变形成的理论组合表现 |
| 等权参考，含零权重成员 | 使用原估值中的等权参考净值和等权日收益；当日所有非现金成员均参与，包括配置权重为0的观察成员 |

这里不会拿当前草稿成员或当前权重重新计算过去。

如果某日没有非现金成员，该日没有等权观察；系统不会用“等权收益为0”填补。因此，组合的加权结果可能可用，而完整区间的等权结果不可用。

**2．六项指标的口径**

设：

- \(V_0\)：观察区间首日的前收净值。
- \(V_T\)：观察区间最后一个有效交易日的日终净值。
- \(n\)：有效日收益样本数。
- \(r_d\)：每日收益率。

| 页面指标 | 计算含义 | 主要可用条件 |
|---|---|---|
| 累计收益，初始净值1.0 | \(V_T/1.0-1\) | 存在可读原净值；即使区间不完整，也可能仍显示该值 |
| 区间收益，含首日正常收益 | \(V_T/V_0-1\) | 交易日、估值日期和前序链完整 |
| 最大回撤 | 从包含前收起点的净值序列中，取最大峰值跌幅 | 完整区间，且当前实现要求至少两个有效日收益样本 |
| 年化收益 | \((V_T/V_0)^{252/n}-1\) | 完整区间，至少两个有效日收益样本，结果未超出数值范围 |
| 年化波动 | 日收益的样本标准差 × \(\sqrt{252}\) | 完整区间，至少两个有效日收益样本 |
| 夏普比率 | 日超额收益均值 ÷ 日超额收益样本标准差 × \(\sqrt{252}\) | 满足样本条件，且具有明确的无风险日收益配置，超额收益标准差不为0 |

**区间收益包含所选起始日的正常收益。**

例如，假设：

| 日期 | 净值 |
|---|---:|
| 12月16日，区间前收 | 1.0000 |
| 12月17日 | 1.0100 |
| 12月18日 | 1.0300 |

选择12月17日至18日，主区间收益是 `1.0300 ÷ 1.0000 − 1 = 3.00%`。

默认起止日期相同，因此刚进入页面直接分析时，经常只有一个日收益样本；此时区间收益可能可用，最大回撤、年化、波动和夏普会显示不可用原因。

对应源码：[表现计算](./data-server/app/service/portfolio_performance.py:87)、[公共风险指标计算](./data-server/app/service/investment_performance.py:28)。

**3．净值曲线与数值形式**

主曲线展示原组合净值和原等权参考净值，不会将观察区间起点统一重置为1。曲线前面会补入“前收起点”。

- 原前序关系不连续，即 `linked=false` 时，曲线插入空点断线。
- 没有等权观察的日期，等权曲线使用空点。
- 曲线使用全部返回点，不因每日表格分页而改变。
- 图形绘制时转为 JavaScript 数值，因此属于近似展示。

普通展示格式为：

| 数据 | 展示形式 |
|---|---|
| 净值、归一价值变化和差异 | 4位小数 |
| 收益、波动、回撤和贡献 | 百分数，2位小数 |
| 夏普比率 | 普通小数，4位小数 |
| 不可用指标 | `不可用：具体原因` |
| 每日表中的空数值 | 通常显示 `—` |

后端正式计算及结果数据使用18位小数文本；页面舍入不参与计算或保存。

对应源码：[曲线配置](./frontend/src/views/portfolio/PortfolioPerformance.vue:235)、[统一数值展示](./frontend/src/utils/investmentDisplay.ts:1)。

**4．可选基准比较**

基准取自**本次分析时组合主档配置的基准代码**，不能在本页临时选择。

比较需要满足：

- 基准数据可读取，且每日标的和日期正确、记录唯一、收盘价为正。
- 来源明确提供收益口径。
- 至少有两个双方共同有效日期。
- 组合主区间完整。

接受的来源口径为：

| 指数序列 | 收益口径 |
|---|---|
| `PRICE_INDEX` | `PRICE_RETURN` |
| `TOTAL_RETURN_INDEX` | `TOTAL_RETURN` |

常见状态：

| 状态 | 含义 |
|---|---|
| `NOT_CONFIGURED` | 组合没有配置基准 |
| `BASIS_UNKNOWN` | 来源无法确认指数序列及收益口径 |
| `UNAVAILABLE` | 数据、组合区间或共同日期不满足比较要求 |
| `AVAILABLE` | 比较有效 |

双方在**第一个共同有效交易日的日终**分别归一为1，再计算比较收益：

```text
组合比较收益 = 末个共同日组合净值 / 首个共同日组合净值 − 1
基准比较收益 = 末个共同日基准收盘价 / 首个共同日基准收盘价 − 1
超额差值     = 组合比较收益 − 基准比较收益
```

这与主区间的“首日前收”起点不同。上面的示例中，主区间收益为3.00%，基准区域的组合收益则为 `1.0300 ÷ 1.0100 − 1 ≈ 1.98%`。

基准不可用时，独立组合自身的表现分析仍可正常展示。

对应源码：[基准归一及来源校验](./data-server/app/service/account_returns.py:246)。

**5．成分收益贡献与对账**

贡献表示某个标的对**组合整体收益率**的贡献。页面显示某标的贡献 `2.00%`，应理解为对组合收益贡献约2个百分点，而不是该标的自身上涨2%，也不是贡献占比2%。

设某日某成员：

- 期初归一价值为 \(B_{i,d}\)。
- 正常日收益率为 \(r_{i,d}\)。
- 组合前收净值为 \(V_{d-1}\)。

计算关系为：

```text
当日价值收益 = B(i,d) × r(i,d)

成员当日贡献 = 当日价值收益 / V(d−1)

成员区间贡献 = 区间内该成员每日价值收益之和 / 区间前收净值V0

区间对账差异 = 区间收益 − 成分贡献合计
```

这里使用原估值已经处理过配置和权益事件的期初价值，不重新估值、不重复增加分红、不额外扣费。现金收益贡献按当前规则为0。

每日明细中：

| 字段 | 单位与含义 |
|---|---|
| 净值变化 | 当日净值 − 前收净值，归一价值单位 |
| 正常日贡献 | 当日全部成分价值收益 ÷ 前收净值，收益率 |
| 归一价值差异 | 净值变化 − 当日全部成分价值收益，归一价值单位 |

两种“差异”单位不同：顶部区间差异是收益率，每日差异是归一价值，均不是货币金额。

其他规则：

- 区间内已经退出的标的仍保留其历史贡献。
- 成分表按资产代码排序，当前没有按贡献大小排序功能。
- 资产类别按各日历史配置归类。
- 当前实现没有历史行业版本，因此行业统一归入 `UNKNOWN`。
- 区间不完整时，仍可展示可读日期的部分成员贡献，但会明确提示只能用于诊断。

对应源码：[成分贡献计算](./data-server/app/service/portfolio_performance.py:214)。

**四、三类核心操作对应的接口**

统一前缀：

```text
/api/v1/research/portfolios/{portfolioId}/performance
```

| 页面动作 | HTTP接口 | 是否计算 | 是否写库 |
|---|---|---|---|
| 分析并保存 | `POST 前缀` | 是 | 新增分析记录 |
| 首次加载历史、刷新历史、翻历史页 | `GET 前缀/results?pageNo=1&pageSize=20` | 否 | 否 |
| 查看结果 | `GET 前缀/results/{reportId}` | 否 | 否 |

后端另有 `GET 前缀?fromDate=...&toDate=...`，用于即时分析但不保存；**当前页面按钮使用的是POST保存接口**。

页面提交示例：

```json
{
  "fromDate": "2026-12-17",
  "toDate": "2026-12-18",
  "endSnapshotId": "",
  "eventId": "a632c181-4a18-4e7c-847d-ab9fd1dfcdb8"
}
```

日期、估值ID和事件ID是逻辑条件；净值、成分收益、物理数据库定位均由服务端取得，不能由页面提交。

返回的完整分析记录结构为：

```text
id、portfolioId、eventId
fromDate、toDate、endSnapshotId、createdAt
result
 ├─ rules：计算口径及数据覆盖
 ├─ weighted：配置权重表现
 ├─ equal：等权参考表现
 ├─ points：每日原净值及引用
 ├─ benchmark：基准比较及来源证据
 ├─ contributions：每日、成员和分类贡献及对账
 └─ diagnostics：诊断信息
```

对应源码：[前端API封装](./frontend/src/api/portfolio/portfolioApi.ts:287)、[后端Controller](./backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/controller/PortfolioPerformanceController.java:17)。

**五、“分析并保存”的后端完整链路**

```mermaid
flowchart TD
    UI["PortfolioPerformance.vue<br/>load → execute"] --> API["portfolioApi → Axios"]
    API --> GW["网关 /api/v1/research/**"]
    GW --> C["PortfolioPerformanceController.create"]
    C --> R["PortfolioPerformanceReportServiceImpl.create<br/>事务、主档锁、幂等检查"]
    R --> S["PortfolioPerformanceServiceImpl.analyze"]
    S --> P[("P域：组合、原估值、原配置和成员")]
    S --> A["A域：已发布交易日历"]
    S --> M["M域：可选基准的数据集读取绑定"]
    S --> PY["Feign → Python<br/>portfolio-performance/evaluate"]
    PY --> B[("可选：绑定对应的指数日线物理表")]
    PY --> CALC["原事实复核、表现计算、贡献计算"]
    CALC --> V["Java核验结果身份、原值和数值协议"]
    V --> SAVE[("新增 research_portfolio_performance")]
    SAVE --> UI
    UI --> H["刷新历史摘要列表"]
```

具体执行过程如下。

1. **前端固定本次提交条件。**
   `load()` 复制表单并用 `crypto.randomUUID()` 生成 `eventId`。`execute()` 清除错误、开启加载状态，再调用保存接口。

2. **网关转发到研究服务。**
   Axios 请求使用 `/api/v1/research/...`，网关将其路由到 `invest-research`。响应按统一 `ApiResponse` 约定解包，业务错误转为失败。

3. **进入分析记录创建事务。**
   `PortfolioPerformanceReportServiceImpl.create()` 使用 `REPEATABLE_READ` 事务，校验事件ID，锁定组合主档，并查询 `(portfolio_id,event_id)` 是否已存在。

4. **处理幂等。**
   相同事件ID、相同条件返回已有结果；相同事件ID、不同条件返回 `40901`。
   页面每次点击都会生成新事件ID，因此用户再次点击相同条件，通常会新增一份分析。

5. **校验分析条件和组合来源。**
   检查起止日期、未来止日、区间长度、组合存在性和独立组合来源。

6. **读取原估值链。**
   留空末端ID时，按 `current_slot` 读取当前有效估值。指定末端ID时，沿 `previous_snapshot_id` 回溯，然后按日期顺序分析。

7. **复核每份历史原事实。**
   读取快照的 `result_json`、对应历史配置和冻结成员，核对组合归属、日期、修订、配置身份、成员名称、权重及原净值。区间首日前序快照也会读取，用于建立前收起点。

8. **读取外部分析依据。**
   通过A域接口取得已发布交易日历；如果配置了基准，通过M域接口取得指数日线的物理读取绑定。无风险参数来自应用配置。

9. **调用Python。**
   Java组装 `PortfolioPerformancePlan`，经 `DataServiceClient.evaluatePortfolioPerformance()` 调用：

   ```text
   POST /api/v1/research/portfolio-performance/evaluate
   ```

   Python先读取可选基准数据，再复核原事实，计算加权和等权指标、比较曲线、成员贡献和对账结果。

10. **校验、保存并返回。**
    Java核验返回的组合、版本、日期、点数、快照引用、原净值和指标格式。通过后，将完整结果写入分析表；失败时事务回滚，不留下成功分析记录。前端显示结果，并单独请求历史列表。

对应源码：[报告创建事务](./backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceReportServiceImpl.java:46)、[原事实读取与校验](./backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceServiceImpl.java:82)、[Python计算入口](./data-server/app/service/portfolio_performance.py:393)。

**六、最终读取与写入的数据库实体**

**1．P域核心业务表**

| 实体 / 数据表 | 读取或写入的数据 | 用途 |
|---|---|---|
| `Portfolio` / `research_portfolio` | `id`、`source`、`benchmark_code`、`benchmark_name`等 | 校验组合，确定本次基准；保存分析时锁定主档 |
| `PortfolioSnapshot` / `research_portfolio_snapshot` | 日期、修订、有效槽、配置ID、前序ID、净值、日收益、`result_json` | 提供全部原净值、原成员价值和收益事实 |
| `PortfolioConfiguration` / `research_portfolio_configuration` | 配置ID、组合ID、资产类别等 | 确认该日原配置归属与分类 |
| `PortfolioConfigurationMember` / `research_portfolio_configuration_member` | 配置ID、资产代码、名称、权重、顺序 | 核对冻结成员与快照内容是否一致 |
| `PortfolioPerformanceReport` / `research_portfolio_performance` | 分析条件、事件ID、完整结果JSON、保存时间 | 新增分析、幂等重试、历史列表和结果回看 |

关键关系为：

```text
research_portfolio.id
  ├─ research_portfolio_snapshot.portfolio_id
  │    ├─ configuration_id → research_portfolio_configuration.id
  │    │    └─ research_portfolio_configuration_member.configuration_id
  │    └─ previous_snapshot_id → 前一份原估值快照
  └─ research_portfolio_performance.portfolio_id
```

当前有效估值的实际读取条件为：

```sql
SELECT *
FROM research_portfolio_snapshot
WHERE portfolio_id = :id
  AND current_slot BETWEEN :fromDate AND :toDate
ORDER BY trade_date, id
LIMIT 3661;
```

失效修订的 `current_slot` 不再占用当前日期，因此默认查询不会选中。指定历史末端ID时，则按ID读取，允许追溯失效修订。

**快照JSON是重要的业务事实来源。** 其中包括：

```text
组合：
previousDate、previousNetValue、netValue、dailyReturn
equalNetValue、equalReturn、equalObservation
cashValue、cashWeight

逐成员：
assetCode、assetName、configuredWeight
beginValue、endValue、dailyReturn
```

本页使用这些既有事实，不重新抓取股票成员行情或公司行为。它们上游由组合估值服务生成并写入快照的 `input_json/result_json`；本次表现分析主要消费 `result_json`。

分析结果没有拆成独立指标表、贡献表和曲线表，而是整体保存在 `research_portfolio_performance.result_json` 中。

对应源码：[估值选择SQL](./backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/mapper/PortfolioPerformanceMapper.java:10)、[估值实体](./backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/entity/PortfolioSnapshot.java:12)、[分析结果表结构](./backend/invest-research/invest-research-server/src/main/resources/db/migration/V26__portfolio_performance.sql:3)。

**2．A域交易日历**

调用链为：

```text
PortfolioPerformanceServiceImpl
→ PublishedTradingCalendar.readRange
→ MasterDataClient.publishedRows
→ POST /api/v1/analytics/master-data/search
→ MasterDataServiceImpl.queryPublished
→ MasterDataStore
→ md_market_trade_cal
```

最终消费：

| 数据表 | 主要字段 | 用途 |
|---|---|---|
| `md_market_trade_cal` | `cal_date`、`is_open`、`pretrade_date` | 确定预期交易日，并核验日历连续性 |
| `md_sync_batch` | 主数据类型、发布状态和发布时间等 | 确认该类主数据已有成功发布记录 |

日历缺失或不可用时，会形成诊断；系统不能据此证明区间完整，不会自行推测开市日期。

对应源码：[已发布日历读取](./backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/support/PublishedTradingCalendar.java:68)。

**3．M域基准元数据与实际行情**

仅在配置基准时使用，逻辑数据集固定为：

```text
DS_INDEX_DAILY_PRICE，资产类型 INDEX
```

调用链为：

```text
DailyPriceData.binding
→ POST /api/v1/collection/monitor/datasets/metric-execution/query
→ DatasetServiceImpl.getDatasetsForMetricExecution
→ 返回数据集物理定位、字段映射和时间粒度
```

M域涉及的主要实体表：

| 实体 / 数据表 | 作用 |
|---|---|
| `Dataset` / `dataset` | 数据集身份、状态、资产类别、当前结构及存储映射引用 |
| `DatasetMetadata` / `dataset_metadata` | 时间字段、日粒度等业务元数据 |
| `DataTypeVersion` / `data_type_version` | 当前版本的标准字段结构 |
| `StorageMapping` / `storage_mapping` | 物理schema、表名及数据源引用 |
| `StorageColumnMapping` / `storage_column_mapping` | 标准字段到物理列的映射 |
| `DataSourceConfig` / `data_source_config` | 数据源类型、状态和定位信息 |

Python随后通过 `DatasetReadService.query_rows()`，按基准代码和每个预期交易日读取实际行情。标准字段为：

```text
full_symbol、trade_date、close
以及可选的 series_type、return_basis
```

每日最多读取2条，用于识别重复记录；超过1条视为每日唯一键异常。

**实际行情物理表名由运行时绑定决定，源码没有固定为某一张表。** 因而不能直接把某个测试中的 `price_index` 当作所有环境的真实表名；部署环境应以该数据集实际返回的 `schemaName/tableName/fields` 为准。

对应源码：[数据集绑定解析](./backend/data-collection/data-collection-server/src/main/java/com/exchange/platform/collection/service/impl/DatasetServiceImpl.java:527)、[Python物理行读取](./data-server/app/service/analytics/dataset_read_service.py:86)。

**4．无风险参数**

夏普使用的无风险参数来自应用配置：

```text
investment.performance.risk-free-config-id
investment.performance.risk-free-daily
```

本链路没有为此读取一张无风险利率业务表。缺少身份或日收益参数时，夏普不可用，不默认使用零利率。

**七、历史列表与历史回看的独立链路**

历史列表：

```text
loadHistory()
→ getPortfolioPerformanceHistory()
→ Controller.page()
→ ReportService.page()
→ research_portfolio_performance
```

只读取摘要列，按 `created_at DESC, id DESC` 排序，不加载大体积 `result_json`。列表展示结果ID、起止日期、保存时间和回看按钮。

历史回看：

```text
openReport(reportId)
→ getPortfolioPerformanceReport()
→ Controller.get()
→ ReportService.get()
→ 按reportId读取分析记录、核验组合归属
→ 解析并返回已保存result_json
```

回看不调用Python、日历或当前基准行情，因此后续发生以下变化时，旧分析仍保留当时结果：

- 估值产生新修订。
- 组合草稿或成员发生变化。
- 基准行情更新或缺失。
- 当前无风险参数发生变化。

报告中的 `current` 标记也是**保存当时的状态**，不能解释为对应估值今天仍然有效。指定旧末端估值ID后重新分析，会固定旧估值链，但基准和其他本次依据仍重新读取；需要复现原来整份分析，应回看原分析结果ID。

保存时间由后端以UTC偏移输出，当前表格直接显示该字符串，没有转换为上海本地时间。

对应源码：[历史查询与回看](./backend/invest-research/invest-research-server/src/main/java/com/exchange/platform/research/service/impl/PortfolioPerformanceReportServiceImpl.java:81)。

**八、异常处理及当前使用边界**

| 情况 | 页面或后端行为 | 用户处理方式 |
|---|---|---|
| 起止日期颠倒、止日晚于上海当天、超过3660自然日 | 请求被拒绝，显示错误 | 调整日期 |
| 未发布配置或没有估值 | 可能保存一份带不可用诊断的分析，指标不出有效值 | 先发布并生成估值 |
| 缺少交易日估值、前序链断裂或日历不可用 | 区间收益、风险和完整区间贡献不可用；保留可读数据用于诊断 | 补齐估值或日历后重新分析 |
| 仅一个有效日收益样本 | 风险指标不可用 | 扩大已覆盖的观察区间 |
| 没有无风险配置 | 夏普不可用，其他满足条件的指标仍可用 | 由开发或运维检查配置 |
| 基准未配置、口径未知或行情异常 | 基准比较不可用，组合主表现继续展示 | 检查组合基准及数据来源 |
| 末端估值不属本组合、记录不存在或日期不等于止日 | 请求被拒绝 | 使用正确的估值ID及日期 |
| Python不可用、原事实或返回结果校验失败 | 不保存成功记录；如已有结果则保留，并提示“保留上次成功结果” | 根据错误排查服务或原数据 |
| 历史列表刷新失败 | 显示错误，已有列表继续保留 | 重试刷新 |

还需注意当前前端的几个具体行为：

- **分析成功不等于全部指标可用。** 带 `UNAVAILABLE` 诊断的分析也可能正常保存，需同时查看数据覆盖及指标原因。
- 回看历史结果不会回填顶部日期或末端ID；应以结果标题的区间为准。
- 最近估值日期只用于初始化表单，同一组件内后续变化不会自动重置日期。
- 新分析成功后刷新的是当前历史页，不会自动跳回第一页。
- “查看完整计算依据”展示的是当前页贡献JSON，不包含整份报告的基准证据和全部规则。
- 请求代次机制会忽略过期响应，但不会取消已经提交到后端的计算或保存操作。
- 页面没有导出、删除历史分析或修改已保存结果的入口。

本次已用 `gitnexus-exploring` 辅助定位 `exchange-platform` 调用链。索引比HEAD落后1个提交，相关前端也有未提交修改，因此上述说明均以当前源码为准。已有[Python表现测试](./data-server/tests/test_portfolio_performance.py:75)和[Java集成测试](./backend/invest-research/invest-research-server/src/test/java/com/exchange/platform/research/PortfolioApiIntegrationTest.java:932)覆盖了贡献对账、历史修订和结果冻结等场景；本次仅核读，未重新执行。
