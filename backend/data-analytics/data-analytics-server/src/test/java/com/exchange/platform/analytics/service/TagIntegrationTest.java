package com.exchange.platform.analytics.service;

import java.util.*;
import java.time.LocalDateTime;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import com.exchange.platform.analytics.api.enums.*;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.exchange.platform.analytics.mapper.*;
import com.exchange.platform.analytics.service.impl.*;
import com.exchange.platform.analytics.service.support.*;
import com.exchange.platform.analytics.service.support.AlertEvaluationWriter.WorkItem;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.analytics.api.response.AlertRuleTargetView;
import com.exchange.platform.analytics.api.response.AlertRuleView;
import com.exchange.platform.analytics.entity.AlertRule;
import com.exchange.platform.collection.api.response.execution.DatasetTemporalMetadataView;
import com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView;
import com.exchange.platform.common.core.page.PageResult;
import org.apache.ibatis.session.SqlSessionFactory;

/**
 * 使用临时 MySQL 和真实 Python 条件求值器，覆盖标签来源合并、生命周期和并发回写。
 */
@EnabledIfSystemProperty(named = "analytics.alert.mysql.integration", matches = "true")
class TagIntegrationTest {
    static AlertRuleMySqlFixture db;
    static TagService tags;
    static TagEvaluationWriter leases;
    static AlertEvaluationWriter writer;
    static AlertRuleServiceImpl rules;
    static MarketTargetService market;
    static CollectionDatasetMetadataClient metadata;
    static TagDefinitionMapper definitions;
    static TargetTagSourceMapper sources;

    /**
     * 接入真实 Mapper 与事务代理，只有主数据查询使用受控桩。
     */
    @BeforeAll
    static void start() throws Exception {
        db = new AlertRuleMySqlFixture();
        MybatisConfiguration config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.setDefaultEnumTypeHandler(com.baomidou.mybatisplus.core.handlers.MybatisEnumTypeHandler.class);
        MybatisSqlSessionFactoryBean bean = new MybatisSqlSessionFactoryBean();
        bean.setDataSource(db.dataSource);
        bean.setConfiguration(config);
        SqlSessionFactory factory = bean.getObject();
        for (Class<? extends Object> type : List.of(TagDefinitionMapper.class, TagRuleBindingMapper.class, TargetTagSourceMapper.class,
                TagQueryMapper.class))
            factory.getConfiguration().addMapper(type);
        SqlSessionTemplate session = new SqlSessionTemplate(factory);
        definitions = session.getMapper(TagDefinitionMapper.class);
        sources = session.getMapper(TargetTagSourceMapper.class);
        TagRuleBindingMapper associations = session.getMapper(TagRuleBindingMapper.class);
        market = mock(MarketTargetService.class);
        when(market.findByCodes(any(), any())).thenAnswer(call -> {
            MarketAssetType type = call.getArgument(0);
            Collection<String> codes = call.getArgument(1);
            return codes.stream().filter(c -> !c.equals("MISSING"))
                    .map(c -> new MarketTargetService.TargetRef(type, c, "名称" + c)).toList();
        });
        tags = db.transactional(new TagService(definitions, associations, sources,
                session.getMapper(TagQueryMapper.class), db.rules, market));
        leases = db.transactional(
                new TagEvaluationWriter(definitions, associations, sources, db.rules, db.targets, 300000, 120000));
        AlertEvaluationWriter rawWriter = new AlertEvaluationWriter(db.rules, db.targets, db.runtimes, db.messages, db.metrics);
        rawWriter.setTagWriter(leases);
        writer = db.transactional(rawWriter);
        metadata = mock(CollectionDatasetMetadataClient.class);
        AlertRuleTestFixture.metadata(metadata);
        AlertRuleServiceImpl rawRules = AlertRuleTestFixture.service(db.rules, db.metrics, db.targets, db.runtimes, market, metadata);
        rawRules.setTagService(tags);
        rules = db.transactional(rawRules);
    }

    @AfterAll
    static void stop() throws Exception {
        if (db != null)
            db.close();
    }

    /**
     * 为每个场景重建独立规则、指标和标签，避免状态互相污染。
     */
    @BeforeEach
    void seed() {
        for (String table : List.of("target_tag_source", "tag_rule_binding", "tag_definition"))
            db.jdbc.update("DELETE FROM " + table);
        db.clear();
        db.metrics.insert(AlertRuleTestFixture.metric());
        db.rules.insert(AlertRuleTestFixture.rule());
        tags.save(new TagSaveRequest("T", "持续高增长", MarketAssetType.STOCK, "财务", "#409EFF", "标签公共说明",
                CommonStatus.ENABLED), "alice");
    }

    /**
     * 为基础规则配置标签输出，并显式选择是否发送提醒。
     */
    void configure(boolean notice) {
        AlertRule rule = db.rules.selectForUpdate(1L);
        rules.saveOrUpdateAlertRule(new AlertRuleSaveRequest("R", "规则", RuleType.METRIC, "M",
                MetricAnalysisService.readCondition(rule.getConditionJson()), CommonStatus.ENABLED, null, notice,
                List.of("T"), rule.getConfigVersion()));
    }

    /**
     * 通过规则服务建立候选绑定，再读取当前规则版本构造计算快照。
     */
    WorkItem item(String code) {
        AlertRuleTargetView target = rules.addTarget("R", new AlertRuleTargetSaveRequest(MarketAssetType.STOCK, code));
        AlertRule r = db.rules.selectForUpdate(1L);
        return new WorkItem(1L, r.getConfigVersion(), target.id(), "STOCK", code, "M", r.getConditionJson());
    }

    /**
     * 为候选绑定领取真实租约，模拟调度在计算前准备标签输出。
     */
    WorkItem claimed(String code) {
        WorkItem item = item(code);
        return item.withTagTicket(leases.claim(item));
    }

    Map<String, Object> value(int amount) {
        return AlertMessageServiceTest.value("STOCK", "A", amount, 2);
    }

    /**
     * 将自动来源设为到期，模拟下一次调度重新领取。
     */
    void due() {
        db.jdbc.update(
                "UPDATE target_tag_source SET next_refresh_at=NULL,lease_token=NULL,lease_until=NULL WHERE source_type='RULE'");
    }

    /**
     * 读取经过版本、关联和新鲜度校验后的有效状态。
     */
    String state(String source) {
        return db.jdbc.queryForObject(
                "SELECT effective_state FROM target_tag_effective WHERE source_type=? AND target_code='A'",
                String.class, source);
    }

    /**
     * 建立带特征描述、公开依据和复核日期的共享手工来源。
     */
    void manual(String code) {
        tags.manual("T", new ManualTagRequest(List.of(new ManualTagRequest.Target(MarketAssetType.STOCK, code)), "行业领先",
                "公开年报", LocalDateTime.of(2027, 1, 1, 0, 0)), "alice");
    }

    /**
     * 批次校验失败必须全部回滚；重复打标去重，并保留创建人、更新最后操作人。
     */
    @Test
    void manualBatchIsAtomicDeduplicatedAndKeepsItsCreator() {
        assertThrows(RuntimeException.class,
                () -> tags.manual("T",
                        new ManualTagRequest(
                                List.of(new ManualTagRequest.Target(MarketAssetType.STOCK, "A"),
                                        new ManualTagRequest.Target(MarketAssetType.STOCK, "MISSING")),
                                "说明", null, null),
                        "alice"));
        assertEquals(0, db.jdbc.queryForObject("SELECT COUNT(*) FROM target_tag_source", Integer.class));
        manual("A");
        Map<String, Integer> result = tags.manual("T",
                new ManualTagRequest(List.of(new ManualTagRequest.Target(MarketAssetType.STOCK, "A"),
                        new ManualTagRequest.Target(MarketAssetType.STOCK, "A")), "新描述", null, null),
                "bob");
        assertEquals(1, result.get("processed"));
        assertEquals(0, result.get("added"));
        Map<String, Object> row = db.jdbc.queryForMap("SELECT * FROM target_tag_source");
        assertEquals("alice", row.get("created_by"));
        assertEquals("bob", row.get("updated_by"));
        assertNull(row.get("review_at"));
        assertThrows(RuntimeException.class, () -> tags.delete("T"));
    }

    /**
     * 未初始化候选也计入待确认，仅标签规则完成计算时不生成提醒消息。
     */
    @Test
    void missingInitializationCountsAsPendingAndTagOnlyUpdatesWithoutMessages() {
        configure(false);
        item("A");
        TagQueryRequest q = new TagQueryRequest();
        q.setState("PENDING");
        assertEquals(1, tags.targets("T", q).total());
        WorkItem item = claimed("A");
        assertNotNull(item.tagTicket());
        assertEquals(0, writer.commit(item, value(20)));
        assertEquals("ACTIVE", state("RULE"));
        assertEquals(0, db.jdbc.queryForObject("SELECT COUNT(*) FROM alert_message", Integer.class));
        assertNull(leases.claim(item));
        AlertRuleView listed = rules.getAlertRule("R");
        assertEquals(1, listed.getActiveTagTargetCount());
        assertEquals("T", listed.getOutputTags().get(0).get("tagCode"));
    }

    /**
     * 同报告期修订可撤销自动贡献，但不能删除手工贡献或重复产生消息。
     */
    @Test
    void samePeriodCorrectionDoesNotDeleteManualContributionOrDuplicateMessages() {
        configure(true);
        manual("A");
        WorkItem first = claimed("A");
        assertEquals(1, writer.commit(first, value(20)));
        due();
        WorkItem next = claimed("A");
        assertEquals(0, writer.commit(next, value(5)));
        assertEquals("INACTIVE", state("RULE"));
        assertEquals("ACTIVE", state("MANUAL"));
        assertEquals(1, tags.targets("T", new TagQueryRequest()).total());
        assertEquals(1, db.jdbc.queryForObject("SELECT COUNT(*) FROM alert_message", Integer.class));
        tags.removeManual("T", MarketAssetType.STOCK, "A", "bob");
        assertEquals(0, tags.targets("T", new TagQueryRequest()).total());
    }

    /**
     * 未知结果不继续算作有效命中，同时保留最近确定结论及其依据。
     */
    @Test
    void unknownPreservesDeterminateEvidenceAndIsNotAnActiveHit() {
        configure(false);
        writer.commit(claimed("A"), value(20));
        due();
        WorkItem next = claimed("A");
        LinkedHashMap<String, Object> unknown = new LinkedHashMap<>(value(20));
        unknown.put("groupTruth", "UNKNOWN");
        String id = MetricAnalysisService.readCondition(next.conditionJson()).id();
        unknown.put("conditionResults", Map.of(id, Map.of("truth", "UNKNOWN")));
        writer.commit(next, unknown);
        assertEquals("PENDING", state("RULE"));
        assertEquals(0, tags.targets("T", new TagQueryRequest()).total());
        Map<String, Object> evidence = tags.evidence("T", next.tagTicket().sourceId());
        assertTrue(evidence.containsKey("latestAttempt"));
        assertTrue(evidence.containsKey("lastDeterminate"));
        assertEquals("TRUE", sources.selectById(next.tagTicket().sourceId()).getLastKnownTruth());
    }

    /**
     * 并发领取最多成功一次；过期任务即使迟到也不能覆盖新执行世代。
     */
    @Test
    void leasesRejectLateResultsAndConcurrentClaims() throws Exception {
        configure(false);
        WorkItem item = item("A");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<TagEvaluationWriter.Ticket> a = pool.submit(() -> leases.claim(item));
            Future<TagEvaluationWriter.Ticket> b = pool.submit(() -> leases.claim(item));
            TagEvaluationWriter.Ticket one = a.get(10, TimeUnit.SECONDS);
            TagEvaluationWriter.Ticket two = b.get(10, TimeUnit.SECONDS);
            assertTrue((one == null) != (two == null));
            WorkItem old = item.withTagTicket(one == null ? two : one);
            db.jdbc.update("UPDATE target_tag_source SET lease_until='2000-01-01',next_refresh_at=NULL");
            WorkItem fresh = item.withTagTicket(leases.claim(item));
            writer.commit(fresh, value(5));
            writer.commit(old, value(20));
            assertEquals("INACTIVE", state("RULE"));
        } finally {
            pool.shutdownNow();
        }
    }

    /**
     * 重新绑定或重新启用后，旧绑定和旧激活版本的结果均不可回写。
     */
    @Test
    void removeReaddAndDisableReenableRejectPriorIdentity() {
        configure(false);
        WorkItem old = claimed("A");
        rules.removeTarget("R", MarketAssetType.STOCK, "A");
        WorkItem fresh = claimed("A");
        writer.commit(old, value(20));
        assertEquals("PENDING", state("RULE"));
        writer.commit(fresh, value(20));
        assertEquals("ACTIVE", state("RULE"));
        tags.status("T", CommonStatus.DISABLED, "alice");
        assertEquals("INACTIVE", state("RULE"));
        tags.status("T", CommonStatus.ENABLED, "alice");
        assertEquals("PENDING", state("RULE"));
        writer.commit(fresh, value(20));
        assertEquals("PENDING", state("RULE"));
        writer.commit(claimed("A"), value(20));
        assertEquals("ACTIVE", state("RULE"));
    }

    /**
     * 旧请求保留输出，版本冲突原子回滚，更换标签时撤销旧自动贡献。
     */
    @Test
    void oldClientPreservesOutputsVersionConflictRollsBackAndSwitchingTagsRevokesOldOutput() {
        configure(false);
        writer.commit(claimed("A"), value(20));
        AlertRuleView before = rules.getAlertRule("R");
        rules.saveOrUpdateAlertRule(new AlertRuleSaveRequest("R", "改名", RuleType.METRIC, "M", before.getCondition(),
                CommonStatus.ENABLED, "说明"));
        AlertRuleView saved = rules.getAlertRule("R");
        assertFalse(saved.isNotificationEnabled());
        assertEquals(1, saved.getOutputTags().size());
        assertThrows(RuntimeException.class, () -> rules.saveOrUpdateAlertRule(new AlertRuleSaveRequest("R", "冲突",
                RuleType.METRIC, "M", before.getCondition(), CommonStatus.ENABLED, null, true, List.of(), 0L)));
        tags.save(new TagSaveRequest("NEXT", "新标签", MarketAssetType.STOCK, null, "#409EFF", null, CommonStatus.ENABLED),
                "alice");
        rules.saveOrUpdateAlertRule(new AlertRuleSaveRequest("R", "规则", RuleType.METRIC, "M", before.getCondition(),
                CommonStatus.ENABLED, null, false, List.of("NEXT"), saved.getConfigVersion()));
        assertEquals(0, tags.targets("T", new TagQueryRequest()).total());
        TagQueryRequest pending = new TagQueryRequest();
        pending.setState("PENDING");
        assertEquals(1, tags.targets("NEXT", pending).total());
    }

    /**
     * 切换提醒开关不丢失标签；启停规则不会绕过原有提醒水位。
     */
    @Test
    void ruleStatusAndNotificationTogglePreserveTagAndAlertSemantics() {
        configure(false);
        writer.commit(claimed("A"), value(20));
        AlertRuleView r = rules.getAlertRule("R");
        rules.saveOrUpdateAlertRule(new AlertRuleSaveRequest("R", "规则", RuleType.METRIC, "M", r.getCondition(),
                CommonStatus.ENABLED, null, true, null, r.getConfigVersion()));
        assertEquals("ACTIVE", state("RULE"));
        rules.updateAlertRuleStatus("R", CommonStatus.DISABLED);
        assertEquals("INACTIVE", state("RULE"));
        rules.updateAlertRuleStatus("R", CommonStatus.ENABLED);
        assertEquals("PENDING", state("RULE"));
        assertEquals(0, writer.commit(claimed("A"), value(20)));
        assertEquals("ACTIVE", state("RULE"));
    }

    /**
     * 多个来源合并成一个标的，来源分页、审计信息和刷新待处理数量保持准确。
     */
    @Test
    void listFiltersCountsAndSourcePagingDoNotCountSourcesAsTargets() {
        configure(false);
        manual("A");
        writer.commit(claimed("A"), value(20));
        TagQueryRequest q = new TagQueryRequest();
        q.setSourceType("BOTH");
        assertEquals(1, tags.list(q).total());
        assertEquals(1, ((Number) tags.list(q).records().get(0).get("activeTargetCount")).intValue());
        PageResult<Map<String, Object>> result = tags.sources("T", MarketAssetType.STOCK, "A", 1, 1);
        assertEquals(2, result.total());
        assertEquals(1, result.records().size());
        assertTrue(result.records().get(0).containsKey("updatedAt"));
        assertEquals(List.of("MANUAL", "RULE"),
                tags.targets("T", new TagQueryRequest()).records().get(0).get("sourceTypes"));
        assertEquals(1L, ((Number) tags.refresh("R").get("pendingTargetCount")).longValue());
        assertEquals("PENDING", state("RULE"));
        q.setTargetType(MarketAssetType.INDEX);
        assertEquals(0, tags.list(q).total());
        AlertRuleQueryRequest filter = new AlertRuleQueryRequest();
        filter.setOutputMode("TAG");
        assertEquals(1, rules.getAlertRuleList(filter).total());
    }

    /**
     * 提醒已持续满足时仍可初始化标签，后续计算异常进入待确认。
     */
    @Test
    void evaluatorSchedulerInitializesTagFromAnAlreadyTrueAlertAndCapturesFailures() {
        configure(true);
        WorkItem item = item("A");
        writer.commit(item, value(20));
        MetricValueQueryService values = mock(MetricValueQueryService.class);
        when(values.evaluate(any(), anyList(), any(), anyString(), any(), any(), any()))
                .thenReturn(TemporalTestSupport.evaluation(Map.of("A", value(20))));
        AlertMessageServiceImpl evaluator = new AlertMessageServiceImpl(db.rules, db.messages, db.targets, db.metrics, values, writer);
        evaluator.setTagWriter(leases);
        assertEquals(0, evaluator.evaluateEnabledRules());
        assertEquals("ACTIVE", state("RULE"));
        due();
        when(values.evaluate(any(), anyList(), any(), anyString(), any(), any(), any()))
                .thenThrow(new IllegalStateException("fixture failure"));
        evaluator.evaluateEnabledRules();
        assertEquals("PENDING", state("RULE"));
    }

    /**
     * 验证连续三年逐年严格大于 20%，不能用平均值替代，也不能跳过缺失年度。
     */
    @Test
    void threeAnnualGrowthRatesMustEachExceedTwentyAndMissingYearIsUnknown() throws Exception {
        Map<String, Object> caps = Map.<String, Object>of("dataType", "NUMBER", "semanticType", "PERCENT", "methods", List.of("NONE"),
                "periods", List.of(Map.of("unit", "YEAR", "bases", List.of("REPORT_PERIOD"))), "defaultPeriod",
                Map.of("unit", "YEAR", "basis", "REPORT_PERIOD"), "availableTimeColumn", "ann_date");
        MetricDatasetExecutionView dataset = new com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView();
        dataset.setDatasetStatus(com.exchange.platform.collection.api.enums.DatasetStatus.ENABLED);
        dataset.setFieldTypes(Map.of("value", "DECIMAL"));
        DatasetTemporalMetadataView temporal = new com.exchange.platform.collection.api.response.execution.DatasetTemporalMetadataView();
        temporal.setCategory("FINANCIAL");
        temporal.setUnit("YEAR");
        temporal.setInterval(1);
        temporal.setTimeField("report");
        temporal.setAvailableTimeField("ann");
        dataset.setTemporalMetadata(temporal);
        when(metadata.getDatasetsForMetricExecution(List.of("D"))).thenReturn(Map.of("D", dataset));
        MetricConditionRequest condition = new MetricConditionRequest("growth3y", TemporalTestSupport.raw("M"), "GT",
                Map.of("kind", "CONSTANT", "value", "0.20"),
                Map.of("mode", "ALL", "window", Map.of("length", 3, "unit", "YEAR", "basis", "REPORT_PERIOD")), null);
        rules.saveOrUpdateAlertRule(new AlertRuleSaveRequest("R", "连续三年净利润同比增长超过20%", RuleType.METRIC, "M", condition,
                CommonStatus.ENABLED, null, false, List.of("T"), 1L));
        writer.commit(claimed("A"), annual(condition, caps, List.of("0.21", "0.25", "0.30")));
        assertEquals("ACTIVE", state("RULE"));
        due();
        writer.commit(claimed("A"), annual(condition, caps, List.of("0.21", "0.20", "0.30")));
        assertEquals("INACTIVE", state("RULE")); // Strictly greater: a three-year average cannot substitute for ALL.
        due();
        writer.commit(claimed("A"), annual(condition, caps, Arrays.asList("0.21", null, "0.30")));
        assertEquals("PENDING", state("RULE"));
        assertEquals(0, db.jdbc.queryForObject("SELECT COUNT(*) FROM alert_message", Integer.class));
    }

    /**
     * 将年度同比值送入真实求值器，空年度不伪造数据点。
     */
    private Map<String, Object> annual(MetricConditionRequest condition, Map<String, Object> caps, List<String> values)
            throws Exception {
        ArrayList<Map<String, Object>> points = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < values.size(); i++)
            if (values.get(i) != null)
                points.add(Map.of("periodKey", (2022 + i) + "-12-31", "value", values.get(i), "sourceTime",
                        (2023 + i) + "-03-01"));
        return TemporalTestSupport.evaluate(Map.of("sources",
                Map.of("A", Map.of("M", Map.of("rows", points, "outputUnit", "%", "capabilities", caps))),
                "expressions", List.of(), "groups",
                List.of(Map.of("conditions", List.of(MetricAnalysisService.map(condition)))), "groupOperator", "AND",
                "targetType", "STOCK")).get("A");
    }

    /**
     * 同一标签的各规则来源独立贡献，移除一个来源不影响其他来源，并拒绝跨类型手工打标。
     */
    @Test
    void multipleRulesContributeIndependentlyToOneTargetAndTypesCannotMix() {
        configure(false);
        writer.commit(claimed("A"), value(20));
        AlertRuleView original = rules.getAlertRule("R");
        rules.saveOrUpdateAlertRule(new AlertRuleSaveRequest("R2", "另一条规则", RuleType.METRIC, "M",
                original.getCondition(), CommonStatus.ENABLED, null, false, List.of("T"), null));
        AlertRule rule = db.rules.selectByCodeForUpdate("R2");
        AlertRuleTargetView binding = rules.addTarget("R2", new AlertRuleTargetSaveRequest(MarketAssetType.STOCK, "A"));
        WorkItem next = new WorkItem(rule.getId(), rule.getConfigVersion(), binding.id(), "STOCK", "A", "M",
                rule.getConditionJson());
        writer.commit(next.withTagTicket(leases.claim(next)), value(20));
        assertEquals(1, tags.targets("T", new TagQueryRequest()).total());
        assertEquals(2, tags.sources("T", MarketAssetType.STOCK, "A", 1, 20).total());
        rules.removeTarget("R", MarketAssetType.STOCK, "A");
        assertEquals(1, tags.targets("T", new TagQueryRequest()).total());
        assertThrows(RuntimeException.class, () -> tags.manual("T", new ManualTagRequest(
                List.of(new ManualTagRequest.Target(MarketAssetType.INDEX, "A")), null, null, null), "alice"));
        rules.removeTarget("R2", MarketAssetType.STOCK, "A");
        assertEquals(0, tags.targets("T", new TagQueryRequest()).total());
    }
}
