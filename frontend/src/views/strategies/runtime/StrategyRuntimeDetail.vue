<template>
  <el-card class="runtime-detail original" shadow="never" v-loading="detailLoading">
    <template #header>
      <div class="section-heading">
        <div>
          <span class="eyebrow">运行档案</span>
          <h2>{{ kinds[kind] }}详情</h2>
        </div>
        <el-tag v-if="selected" :type="statusType(selected.record.status)" effect="light">{{
          statusLabel(selected.record.status)
        }}</el-tag>
      </div>
    </template>
    <el-form class="record-lookup" inline @submit.prevent="open(lookupKind, lookupId)">
      <el-form-item label="记录类型"
        ><el-select v-model="lookupKind"
          ><el-option
            v-for="(label, value) in kinds"
            :key="value"
            :label="label"
            :value="value" /></el-select
      ></el-form-item>
      <el-form-item label="记录编号"
        ><el-input v-model="lookupId" placeholder="输入记录编号" maxlength="40"
      /></el-form-item>
      <el-button data-action="original" @click="open(lookupKind, lookupId)">查看记录</el-button>
    </el-form>
    <el-alert v-if="detailError" :title="detailError" type="error" :closable="false" />
    <template v-if="selected">
      <el-descriptions class="identity-summary" :column="2" border>
        <el-descriptions-item label="记录编号">{{ selected.record.id }}</el-descriptions-item>
        <el-descriptions-item label="策略 / 版本"
          >{{ selected.record.strategyId }} @ {{ selected.record.version }}</el-descriptions-item
        >
        <el-descriptions-item label="运行环境">{{
          environmentLabel(selected.instance.environment)
        }}</el-descriptions-item>
        <el-descriptions-item label="执行对象">{{
          selected.instance.executionObjectId
        }}</el-descriptions-item>
        <el-descriptions-item label="环境批次">{{
          selected.instance.environmentAttemptId
        }}</el-descriptions-item>
        <el-descriptions-item label="计划执行时间">{{
          selected.record.logicalTime || '不适用'
        }}</el-descriptions-item>
        <el-descriptions-item label="实际执行时间">{{
          selected.event?.actualTime || '未记录'
        }}</el-descriptions-item>
        <el-descriptions-item label="记录时间">{{
          selected.record.recordedAt
        }}</el-descriptions-item>
        <el-descriptions-item label="结束时间">{{
          selected.record.finishedAt || '尚未结束或不适用'
        }}</el-descriptions-item>
        <el-descriptions-item v-if="selected.record.attemptNo" label="执行次数"
          >第 {{ selected.record.attemptNo }} 次</el-descriptions-item
        >
      </el-descriptions>
      <p class="section-note">执行状态、决策结果与采用情况分别记录，可在下方查看。</p>
      <div class="original-links">
        <el-button
          v-if="selected.record.eventId"
          link
          @click="related('runs', { eventId: selected.record.eventId })"
          >本事件全部尝试</el-button
        >
        <el-button link @click="related('events', { instanceId: selected.record.instanceId })"
          >本实例事件</el-button
        >
        <el-button
          v-if="selected.record.decisionId && kind !== 'decisions'"
          link
          @click="open('decisions', selected.record.decisionId)"
          >关联决策</el-button
        >
        <el-button
          v-if="selected.record.runId && kind === 'decisions'"
          link
          @click="open('runs', selected.record.runId)"
          >计算记录</el-button
        >
      </div>
      <div v-if="selected.productControlsSupported" class="controls">
        <el-button :disabled="working || detailLoading" @click="control('status')">{{
          selected.instance.status === 'RUNNING' ? '停止实例' : '启动实例'
        }}</el-button>
        <template v-if="selected.instance.status === 'RUNNING'">
          <el-button
            v-for="eventType in Object.keys(selected.instance.arrangement)"
            :key="eventType"
            :disabled="working || detailLoading"
            @click="control('trigger', eventType)"
            >触发 {{ eventLabel(eventType) }}</el-button
          >
        </template>
        <el-button
          v-if="kind === 'events' && ['PENDING', 'RUNNING'].includes(selected.record.status)"
          :disabled="working || detailLoading"
          @click="control('cancel')"
          >取消事件</el-button
        >
        <el-button
          v-if="kind === 'events' && selected.record.status === 'FAILED'"
          :disabled="working || detailLoading"
          @click="control('retry')"
          >重试事件</el-button
        >
      </div>
      <p v-else>此实例仅供查看；历史实例由所属任务管理。</p>
      <template v-if="selected.result">
        <p>
          计算结果：{{ statusLabel(String(selected.result.status || 'UNKNOWN')) }}；{{
            selected.record.decisionId
              ? '已保存策略决策，采用与成交见环境反馈。'
              : '无关联决策引用；保留输出不表示可采用。'
          }}
        </p>
        <section v-if="configuration" class="configuration detail-section">
          <h3>{{ configuration.allCash ? '全现金配置' : '决策配置' }}</h3>
          <p>仓位与权重以百分比展示。</p>
          <p>
            总仓位 {{ formatRatio(configuration.exposure) }}；现金比例
            {{ formatRatio(configuration.cashWeight) }}
          </p>
          <el-table :data="weights" row-key="targetCode"
            ><el-table-column prop="targetCode" label="标的" /><el-table-column
              prop="weight"
              label="总资产占比"
              ><template #default="{ row }">{{
                formatRatio(row.weight)
              }}</template></el-table-column
            ></el-table
          >
        </section>
        <el-alert
          v-else
          title="计算结果无配置；维持配置、无有效决策或失败均不能解释为清仓。"
          type="info"
          :closable="false"
        />
        <el-collapse>
          <el-collapse-item v-if="isStage" title="阶段结果与依据" name="stages">
            <pre>{{ pretty(calculation) }}</pre>
          </el-collapse-item>
          <el-collapse-item v-else title="完整实现 / 综合子决策与合并依据" name="complete">
            <pre>{{ pretty(calculation) }}</pre>
          </el-collapse-item>
          <el-collapse-item title="诊断与异常" name="diagnostics">
            <pre>{{
              pretty({
                diagnostic: selected.diagnostic,
                diagnostics: selected.result.diagnostics,
              })
            }}</pre>
          </el-collapse-item>
        </el-collapse>
      </template>
      <p v-else>
        尚未保存计算结果。计划 {{ availabilityLabel(selected.planAvailability) }}；结果
        {{ availabilityLabel(selected.resultAvailability) }}。
      </p>
      <el-alert
        v-if="selected.diagnostic"
        :title="pretty(selected.diagnostic)"
        type="warning"
        :closable="false"
      />
      <section
        v-if="selected.record.decisionId"
        class="feedback detail-section"
        v-loading="feedbackLoading"
      >
        <h3>执行反馈</h3>
        <el-alert v-if="feedbackError" :title="feedbackError" type="error" :closable="false" />
        <p v-if="feedback && feedback.status !== 'AVAILABLE'">
          尚无执行反馈{{
            feedback.status === 'NOT_CONNECTED' ? '（环境反馈尚未接通）' : '（等待环境反馈）'
          }}；计算成功不表示采用或成交。
        </p>
        <div
          class="feedback-record"
          v-for="item in feedback?.records"
          :key="`${item.source}:${item.feedbackId}`"
        >
          <p>
            {{ environmentLabel(item.source) }} / {{ item.feedbackId }} @ {{ item.revision }}；采用
            {{ feedbackLabel(item.adoptionStatus) }}；处理
            {{ feedbackLabel(item.executionStatus) }}；生效
            {{ item.effectiveAt || '未生效' }}
          </p>
          <p>{{ runtimeText(item.reason || '') }}</p>
          <div class="reference-links">
            <el-button
              v-for="reference in item.references"
              :key="`${reference.kind}:${reference.id}`"
              link
              @click="openEnvironment(reference)"
              >{{ referenceLabel(reference.kind) }} · {{ reference.id }}</el-button
            >
          </div>
        </div>
        <el-button :disabled="feedbackLoading" @click="loadFeedback(selected.record.decisionId)"
          >刷新反馈</el-button
        >
      </section>
      <section v-if="selected.record.decisionId" class="environment-evidence detail-section">
        <h3>执行记录与表现</h3>
        <p class="environment-basis">
          {{ environmentLabel(selected.instance.environment) }} · 执行对象
          {{ selected.instance.executionObjectId }} · 环境批次
          {{ selected.instance.environmentAttemptId }}
        </p>
        <p>展示组合、账户区间或回测批次的已保存结果，不代表单次决策的收益贡献。</p>
        <router-link
          v-if="selected.instance.environment === 'INDEPENDENT_PORTFOLIO'"
          :to="`/portfolio/${encodeURIComponent(selected.instance.executionObjectId)}`"
          >查看组合</router-link
        >
        <router-link
          v-else-if="selected.instance.environment === 'DAILY_ACCOUNT'"
          :to="{ path: '/account', query: { account: selected.instance.executionObjectId } }"
          >查看账户</router-link
        >
        <el-alert v-if="resultsError" :title="resultsError" type="error" :closable="false" />
        <el-table
          :data="environmentResults"
          v-loading="resultsLoading"
          empty-text="暂无已保存的表现或回测结果"
        >
          <el-table-column label="记录类型"
            ><template #default="{ row }">{{ referenceLabel(row.kind) }}</template></el-table-column
          >
          <el-table-column prop="id" label="记录编号" />
          <el-table-column label="查看"
            ><template #default="{ row }"
              ><el-button link @click="openEnvironment(row)">查看记录</el-button></template
            ></el-table-column
          >
        </el-table>
        <el-pagination
          :current-page="resultsPage"
          :page-size="20"
          :total="resultsTotal"
          layout="total, prev, pager, next"
          @current-change="environmentPage"
        />
        <el-button :loading="resultsLoading" @click="loadResults(selected.record.decisionId)"
          >刷新表现记录</el-button
        >
        <section class="interval-tracking">
          <h4>区间表现与贡献</h4>
          <p>
            查询已保存分析，起止日期需与报告一致（含首尾）。区间内可能包含多次决策，贡献不代表单次决策收益。
          </p>
          <el-form inline @submit.prevent="searchAnalyses">
            <el-form-item label="开始日期">
              <el-date-picker
                v-model="analysisDates.fromDate"
                value-format="YYYY-MM-DD"
                type="date"
              />
            </el-form-item>
            <el-form-item label="结束日期">
              <el-date-picker
                v-model="analysisDates.toDate"
                value-format="YYYY-MM-DD"
                type="date"
              />
            </el-form-item>
            <el-button data-action="analyses" :loading="analysesLoading" @click="searchAnalyses"
              >查询分析</el-button
            >
          </el-form>
          <el-alert v-if="analysesError" :title="analysesError" type="error" :closable="false" />
          <p v-if="analysesScope" class="analysis-scope">当前结果：{{ analysesScope }}</p>
          <el-table
            :data="intervalAnalyses"
            v-loading="analysesLoading"
            row-key="id"
            empty-text="暂无已保存分析，请先在对应组合、账户或回测页面生成"
          >
            <el-table-column label="来源"
              ><template #default="{ row }">{{
                referenceLabel(row.kind)
              }}</template></el-table-column
            >
            <el-table-column prop="id" label="分析编号" />
            <el-table-column prop="fromDate" label="开始日期" />
            <el-table-column prop="toDate" label="结束日期" />
            <el-table-column label="回看"
              ><template #default="{ row }"
                ><el-button link @click="openEnvironment(row)">读取表现与贡献</el-button></template
              ></el-table-column
            >
          </el-table>
          <el-pagination
            :current-page="analysesPage"
            :page-size="20"
            :total="analysesTotal"
            layout="total, prev, pager, next"
            @current-change="analysisPage"
          />
        </section>
        <div class="environment-original" v-loading="originalLoading">
          <el-alert
            v-if="environmentError"
            :title="environmentError"
            type="error"
            :closable="false"
          />
          <template v-if="environmentOriginal">
            <h4>
              执行记录 · {{ referenceLabel(environmentOriginal.kind) }} ·
              {{ environmentOriginal.referenceId }}
            </h4>
            <p>
              {{ runtimeText(environmentLabel(environmentOriginal.basis)) }} ·
              显示保存时的日期、修订号、状态和失效原因。
            </p>
            <router-link
              v-if="
                ['BACKTEST_ATTEMPT', 'BACKTEST_ANALYSIS'].includes(environmentOriginal.kind) &&
                environmentOriginal.data?.taskId
              "
              :to="{
                path: '/backtest/results',
                query: {
                  taskId: String(environmentOriginal.data.taskId),
                  attemptId: String(
                    environmentOriginal.data.attemptId || environmentOriginal.referenceId,
                  ),
                  analysisId:
                    environmentOriginal.kind === 'BACKTEST_ANALYSIS'
                      ? environmentOriginal.referenceId
                      : undefined,
                },
              }"
              >查看回测结果</router-link
            >
            <StrategyPerformanceOriginal :evidence="environmentOriginal" />
            <el-collapse
              ><el-collapse-item title="完整记录与依据">
                <pre class="environment-original-json">{{ pretty(environmentOriginal.data) }}</pre>
              </el-collapse-item></el-collapse
            >
          </template>
        </div>
        <div class="projection-section">
          <h4>决策目标与当前持仓快照</h4>
          <p>
            决策时点
            {{
              selected.record.logicalTime || '未留存'
            }}；决策输入见下方快照。当前持仓按快照日期与修订号展示。
          </p>
          <el-button
            :loading="projectionLoading"
            @click="loadProjection(selected.record.decisionId)"
            >读取当前持仓快照</el-button
          >
          <el-alert
            v-if="projectionError"
            :title="projectionError"
            type="error"
            :closable="false"
          />
          <template v-if="projection">
            <p>
              {{ runtimeText(projection.comparison?.reason || '') }}；快照日期
              {{ projection.comparison?.asOf || projection.data?.asOf || '未知' }}
            </p>
            <el-table
              v-if="projection.comparison?.status === 'AVAILABLE'"
              :data="projection.comparison.rows"
            >
              <el-table-column prop="assetCode" label="标的" /><el-table-column
                prop="targetWeight"
                label="决策目标占比"
                ><template #default="{ row }">{{
                  formatRatio(row.targetWeight)
                }}</template></el-table-column
              >
              <el-table-column prop="actualWeight" label="快照持仓占比"
                ><template #default="{ row }">{{
                  formatRatio(row.actualWeight)
                }}</template></el-table-column
              ><el-table-column label="持仓偏差（百分点）"
                ><template #default="{ row }">{{
                  ratioNumber(row.difference)
                }}</template></el-table-column
              >
            </el-table>
            <p v-else>偏离未知；决策目标或同一修订的完整估值不足。</p>
            <el-collapse
              ><el-collapse-item title="当前持仓快照及完整日期/修订依据">
                <pre>{{ pretty(projection.data) }}</pre>
              </el-collapse-item></el-collapse
            >
          </template>
        </div>
      </section>
      <el-collapse class="technical-evidence">
        <el-collapse-item title="策略版本、参数与事件" name="publication">
          <pre>{{
            pretty({
              publication: selected.publication,
              identity: selected.identity,
              event: selected.event,
            })
          }}</pre>
        </el-collapse-item>
        <el-collapse-item title="计算计划与指标依据" name="evidence">
          <pre>{{ pretty({ plan: selected.plan, evidence: selected.result?.evidence }) }}</pre>
        </el-collapse-item>
        <el-collapse-item title="决策输入与上次状态" name="state">
          <pre>{{
            pretty({ investmentState: selected.investmentState, priorState: selected.priorState })
          }}</pre>
        </el-collapse-item>
      </el-collapse>
    </template>
    <el-empty v-else-if="!detailLoading" description="请选择记录类型并输入记录编号" />
  </el-card>
</template>

<script setup lang="ts">
import { formatRatio, ratioNumber } from '/@/utils/investmentDisplay';
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { ElMessageBox } from 'element-plus';
import StrategyPerformanceOriginal from './StrategyPerformanceOriginal.vue';
import {
  runtimeKinds as kinds,
  statusLabel,
  statusType,
  environmentLabel,
  eventLabel,
  feedbackLabel,
  availabilityLabel,
  runtimeText,
} from '/@/utils/strategyRuntimePresentation';
import {
  changeRuntimeEvent,
  controlRuntime,
  getRuntime,
  getRuntimeFeedback,
  getRuntimeResults,
  getRuntimeAnalyses,
  getRuntimeOriginal,
  getRuntimeProjection,
  triggerRuntime,
} from '/@/api/strategy/runtimeApi';
import type {
  RuntimeAnalysisReference,
  RuntimeDetail,
  RuntimeReference,
  RuntimeEnvironmentEvidence,
  RuntimeFeedback,
  RuntimeKind,
} from '/@/types/strategyRuntime';

/** 运行详情独立加载；采用、表现与持仓快照的失败互不遮蔽。 */
const route = useRoute();
const router = useRouter();
const kind = ref<RuntimeKind>('decisions');
const lookupKind = ref<RuntimeKind>('decisions');
const lookupId = ref('');
const selected = ref<RuntimeDetail>();
let selectedKind: RuntimeKind | undefined;
const feedback = ref<RuntimeFeedback>();
const originalId = ref('');
const detailLoading = ref(false);
const feedbackLoading = ref(false);
const working = ref(false);
const detailError = ref('');
const feedbackError = ref('');
let detailToken = 0;
let feedbackToken = 0;
let controlToken = 0;
const environmentResults = ref<RuntimeReference[]>([]);
const resultsPage = ref(1);
const resultsTotal = ref(0);
const resultsLoading = ref(false);
const resultsError = ref('');
const environmentOriginal = ref<RuntimeEnvironmentEvidence>();
const originalLoading = ref(false);
const environmentError = ref('');
const projection = ref<RuntimeEnvironmentEvidence>();
const projectionLoading = ref(false);
const projectionError = ref('');
let resultsToken = 0;
let originalToken = 0;
let projectionToken = 0;
const analysisDates = reactive({ fromDate: '', toDate: '' });
const intervalAnalyses = ref<RuntimeAnalysisReference[]>([]);
const analysesPage = ref(1);
const analysesTotal = ref(0);
const analysesLoading = ref(false);
const analysesError = ref('');
const analysesScope = ref('');
let analysesToken = 0;
let submittedAnalysisInterval = '';

/** The submitted route interval owns the result; editing the draft cannot relabel a saved page. */
async function loadAnalyses(id: string) {
  const token = ++analysesToken;
  const fromDate = text(route.query.analysisFrom) || undefined;
  const toDate = text(route.query.analysisTo) || undefined;
  const pageNo = analysesPage.value;
  analysesLoading.value = true;
  analysesError.value = '';
  try {
    const result = await getRuntimeAnalyses(id, { fromDate, toDate, pageNo, pageSize: 20 });
    if (token !== analysesToken) return;
    intervalAnalyses.value = result.records;
    analysesTotal.value = result.total;
    analysesScope.value = `${id} · ${fromDate || '全部区间'}${
      toDate ? ' 至 ' + toDate : ''
    } · 第 ${pageNo} 页`;
  } catch (error) {
    if (token === analysesToken)
      analysesError.value = `区间分析读取失败${
        analysesScope.value ? '，保留所示范围上次结果' : ''
      }：${runtimeText(error instanceof Error ? error.message : String(error))}`;
  } finally {
    if (token === analysesToken) analysesLoading.value = false;
  }
}
/** Commit both date fields together and reset pagination. */
async function searchAnalyses() {
  await navigate({
    ...(route.query as Record<string, string>),
    analysisFrom: analysisDates.fromDate || '',
    analysisTo: analysisDates.toDate || '',
    analysisPage: '1',
  });
}
/** Paging reuses submitted dates, never the currently edited form. */
async function analysisPage(value: number) {
  await navigate({ ...(route.query as Record<string, string>), analysisPage: String(value) });
}

function referenceLabel(kind: string): string {
  return (
    (
      {
        RESULT: '采用与执行',
        CONFIGURATION: '投资配置',
        PLAN: '调仓方案',
        ORDER: '委托记录',
        TRADE: '实际成交',
        INVESTMENT_STATE: '投资状态',
        PERFORMANCE: '已保存表现',
        BACKTEST_ATTEMPT: 'B环境批次',
        BACKTEST_ANALYSIS: '回测分析',
        PORTFOLIO_ANALYSIS: '组合区间表现与贡献',
        ACCOUNT_ANALYSIS: '账户区间表现与贡献',
      } as Record<string, string>
    )[kind] || kind
  );
}
/** All environment reads are invalidated independently from the immutable S detail. */
function resetEnvironment(preserveAnalyses = false) {
  ++resultsToken;
  ++originalToken;
  ++projectionToken;
  ++analysesToken;
  if (!preserveAnalyses) {
    intervalAnalyses.value = [];
    analysesTotal.value = 0;
    analysesScope.value = '';
  }
  analysesError.value = '';
  analysesLoading.value = false;
  environmentResults.value = [];
  environmentOriginal.value = undefined;
  projection.value = undefined;
  resultsError.value = '';
  environmentError.value = '';
  projectionError.value = '';
  resultsLoading.value = false;
  originalLoading.value = false;
  projectionLoading.value = false;
}
async function loadResults(id: string) {
  const token = ++resultsToken;
  resultsLoading.value = true;
  resultsError.value = '';
  environmentResults.value = [];
  try {
    const page = await getRuntimeResults(id, resultsPage.value, 20);
    if (token !== resultsToken) return;
    environmentResults.value = page.records;
    resultsTotal.value = page.total;
  } catch (error) {
    if (token === resultsToken)
      resultsError.value = `表现记录读取失败：${runtimeText(
        error instanceof Error ? error.message : String(error),
      )}`;
  } finally {
    if (token === resultsToken) resultsLoading.value = false;
  }
}
async function environmentPage(value: number) {
  await navigate({ ...(route.query as Record<string, string>), environmentPage: String(value) });
}
/** Exact reference is a refreshable URL checkpoint; no uploaded object/attempt is trusted. */
async function openEnvironment(reference: RuntimeReference) {
  if (!selected.value?.record.decisionId) return;
  await navigate({
    ...(route.query as Record<string, string>),
    kind: 'decisions',
    id: selected.value.record.decisionId,
    referenceKind: reference.kind,
    referenceId: reference.id,
  });
}
async function loadEnvironmentOriginal(id: string, reference: RuntimeReference) {
  const token = ++originalToken;
  originalLoading.value = true;
  environmentError.value = '';
  environmentOriginal.value = undefined;
  try {
    const result = await getRuntimeOriginal(id, reference);
    if (token === originalToken) environmentOriginal.value = result;
  } catch (error) {
    if (token === originalToken)
      environmentError.value = `执行记录读取失败：${runtimeText(
        error instanceof Error ? error.message : String(error),
      )}`;
  } finally {
    if (token === originalToken) originalLoading.value = false;
  }
}
async function loadProjection(id: string) {
  const token = ++projectionToken;
  projectionLoading.value = true;
  projectionError.value = '';
  projection.value = undefined;
  try {
    const result = await getRuntimeProjection(id, 1, 100);
    if (token === projectionToken) projection.value = result;
  } catch (error) {
    if (token === projectionToken)
      projectionError.value = `当前持仓快照读取失败：${runtimeText(
        error instanceof Error ? error.message : String(error),
      )}`;
  } finally {
    if (token === projectionToken) projectionLoading.value = false;
  }
}

/** Guard unknown original JSON without coercing Decimal strings through JavaScript Number. */
function object(value: unknown): Record<string, unknown> | undefined {
  return value && typeof value === 'object' && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : undefined;
}
const configuration = computed(() => object(selected.value?.result?.configuration));
const weights = computed(() =>
  Object.entries(object(configuration.value?.weights) || {}).map(([targetCode, weight]) => ({
    targetCode,
    weight,
  })),
);
const isStage = computed(() => object(selected.value?.publication?.identity)?.mode === 'STAGE');
const calculation = computed(() => object(selected.value?.result?.evidence)?.calculation);
/** Display only, preserving all recorded decimal text. */
function pretty(value: unknown): string {
  return JSON.stringify(value ?? null, null, 2);
}
/** 所有详情导航先使旧请求失效，重复打开同一链接时仍可刷新。 */
function invalidate(preserveAnalyses = false) {
  resetEnvironment(preserveAnalyses);
  ++detailToken;
  ++feedbackToken;
  ++controlToken;
  detailLoading.value = false;
  feedbackLoading.value = false;
  working.value = false;
}
function text(value: unknown): string {
  return typeof value === 'string' ? value : '';
}
async function navigate(values: Record<string, string>) {
  invalidate(sameOriginal(values));
  const previous = route.fullPath;
  await router.push({ path: '/strategies/runtime/detail', query: values });
  if (route.fullPath === previous) await loadRoute();
}
/** Original-id links survive reload and never derive identity from a name. */
async function open(value: RuntimeKind, id: string) {
  if (!id.trim()) return;
  await navigate({
    ...(route.query as Record<string, string>),
    kind: value,
    id: id.trim(),
    status: value === kind.value ? text(route.query.status) : '',
    referenceKind: '',
    referenceId: '',
    environmentPage: '1',
    analysisPage: '1',
    analysisFrom: '',
    analysisTo: '',
  });
}
/** Related records query the saved event/instance rather than the current editable form. */
async function related(value: RuntimeKind, scope: { eventId?: string; instanceId?: string }) {
  invalidate();
  await router.push({ path: '/strategies/runtime', query: { kind: value, ...scope, pageNo: '1' } });
}
/** Original S read does not depend on successful environment feedback. */
async function loadDetail(value: RuntimeKind, id: string, preserveAnalyses = false) {
  const token = ++detailToken;
  resetEnvironment(preserveAnalyses);
  ++feedbackToken;
  feedback.value = undefined;
  feedbackError.value = '';
  feedbackLoading.value = false;
  if (selected.value?.record.id !== id || selectedKind !== value) selected.value = undefined;
  detailLoading.value = true;
  detailError.value = '';
  try {
    const result = await getRuntime(value, id);
    if (token !== detailToken) return;
    selected.value = result;
    selectedKind = value;
    if (result.record.decisionId) {
      void loadFeedback(result.record.decisionId);
      void loadResults(result.record.decisionId);
      void loadAnalyses(result.record.decisionId);
      if (text(route.query.referenceKind) && text(route.query.referenceId)) {
        void loadEnvironmentOriginal(result.record.decisionId, {
          kind: text(route.query.referenceKind),
          id: text(route.query.referenceId),
        });
      }
    }
  } catch (error) {
    if (token === detailToken)
      detailError.value = `记录读取失败${selected.value ? '，保留上次记录' : ''}：${runtimeText(
        error instanceof Error ? error.message : String(error),
      )}`;
  } finally {
    if (token === detailToken) detailLoading.value = false;
  }
}
/** Isolates source failure/late feedback from the original result and another decision's references. */
async function loadFeedback(id: string) {
  const token = ++feedbackToken;
  feedbackLoading.value = true;
  feedbackError.value = '';
  try {
    const result = await getRuntimeFeedback(id);
    if (token === feedbackToken) feedback.value = result;
  } catch (error) {
    if (token === feedbackToken)
      feedbackError.value = `执行反馈暂不可用：${runtimeText(
        error instanceof Error ? error.message : String(error),
      )}`;
  } finally {
    if (token === feedbackToken) feedbackLoading.value = false;
  }
}
/** Control uses only the selected saved revision; navigation or a stale confirmation invalidates it. */
async function control(action: 'status' | 'trigger' | 'cancel' | 'retry', eventType?: string) {
  if (!selected.value?.productControlsSupported || working.value || detailLoading.value) return;
  const original = selected.value;
  const originalKind = kind.value;
  const token = ++controlToken;
  working.value = true;
  try {
    await ElMessageBox.confirm(
      `确认操作实例 ${original.instance.id}（修订 ${original.instance.revision}）？`,
      '运行控制',
      { confirmButtonText: '确定', cancelButtonText: '取消' },
    );
    if (token !== controlToken) return;
    if (action === 'status')
      await controlRuntime(
        original.instance.id,
        original.instance.revision,
        original.instance.status !== 'RUNNING',
      );
    else if (action === 'trigger' && eventType)
      await triggerRuntime(original.instance.id, eventType);
    else if (action === 'cancel' || action === 'retry')
      await changeRuntimeEvent(original.record.id, action);
    if (token !== controlToken) return;
    await loadDetail(originalKind, original.record.id);
  } catch (error) {
    if (token === controlToken && error !== 'cancel' && error !== 'close')
      detailError.value = `控制失败：${runtimeText(
        error instanceof Error ? error.message : String(error),
      )}`;
  } finally {
    if (token === controlToken) working.value = false;
  }
}
/** Restore submitted filters before loading; old results are never relabeled as a new original identity. */
function sameOriginal(values: Record<string, unknown>): boolean {
  return (
    !!selected.value && text(values.kind) === selectedKind && text(values.id) === originalId.value
  );
}
async function loadRoute() {
  const preserveAnalyses = sameOriginal(route.query);
  invalidate(preserveAnalyses);
  kind.value = Object.prototype.hasOwnProperty.call(kinds, text(route.query.kind))
    ? (text(route.query.kind) as RuntimeKind)
    : 'decisions';
  originalId.value = text(route.query.id);
  lookupId.value = originalId.value;
  lookupKind.value = kind.value;
  resultsPage.value = Number(text(route.query.environmentPage) || '1');
  analysesPage.value = Number(text(route.query.analysisPage) || '1');
  const interval = JSON.stringify([route.query.analysisFrom || '', route.query.analysisTo || '']);
  if (!preserveAnalyses || interval !== submittedAnalysisInterval) {
    analysisDates.fromDate = text(route.query.analysisFrom);
    analysisDates.toDate = text(route.query.analysisTo);
  }
  submittedAnalysisInterval = interval;
  if (originalId.value) await loadDetail(kind.value, originalId.value, preserveAnalyses);
  else {
    selected.value = undefined;
    feedback.value = undefined;
    detailError.value = '';
  }
}
watch(
  () => route.query,
  () => {
    void loadRoute();
  },
  { immediate: true },
);
onBeforeUnmount(invalidate);
</script>

<style scoped>
.runtime-detail {
  border-radius: 12px;
  min-width: 0;
}
.section-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}
.eyebrow {
  display: block;
  margin-bottom: 6px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
h2 {
  margin: 0;
  font-size: 20px;
  color: var(--el-text-color-primary);
}
h3 {
  margin: 0 0 14px;
  padding-left: 10px;
  border-left: 3px solid var(--el-color-primary);
  font-size: 17px;
  color: var(--el-text-color-primary);
}
h4 {
  margin: 0 0 12px;
  font-size: 15px;
  color: var(--el-text-color-primary);
}
p {
  margin: 10px 0;
  color: var(--el-text-color-regular);
  line-height: 1.8;
  overflow-wrap: anywhere;
}
.section-note {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.record-lookup {
  display: flex;
  flex-wrap: wrap;
  gap: 0 12px;
  padding-bottom: 10px;
  margin-bottom: 18px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}
.record-lookup :deep(.el-form-item) {
  margin-right: 0;
}
.record-lookup :deep(.el-select) {
  width: 150px;
}
.identity-summary :deep(.el-descriptions__table) {
  table-layout: fixed;
}
.identity-summary :deep(.el-descriptions__label) {
  width: 110px;
  font-weight: 500;
}
.identity-summary :deep(.el-descriptions__content) {
  overflow-wrap: anywhere;
  line-height: 1.8;
}
.original-links,
.controls,
.reference-links {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 16px;
  margin: 14px 0;
}
.original-links :deep(.el-button),
.controls :deep(.el-button),
.reference-links :deep(.el-button) {
  margin-left: 0;
  white-space: normal;
  height: auto;
  min-height: 24px;
  text-align: left;
}
.controls {
  padding: 14px 16px;
  background: var(--el-fill-color-light);
  border-radius: 8px;
}
.controls :deep(.el-button) {
  min-height: 32px;
}
.detail-section {
  margin-top: 24px;
  padding: 22px 0 0;
  border-top: 1px solid var(--el-border-color-lighter);
}
.configuration {
  padding: 20px;
  background: var(--el-color-primary-light-9);
  border: 1px solid var(--el-color-primary-light-8);
  border-radius: 10px;
  margin-bottom: 18px;
}
.configuration > p {
  margin-bottom: 14px;
}
.feedback-record {
  margin: 14px 0;
  padding: 12px 16px;
  background: var(--el-fill-color-lighter);
  border-radius: 8px;
}
.environment-basis {
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.interval-tracking,
.projection-section {
  margin-top: 26px;
  padding-top: 22px;
  border-top: 1px solid var(--el-border-color-lighter);
}
.interval-tracking > p,
.projection-section > p {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}
.interval-tracking :deep(.el-form) {
  display: flex;
  flex-wrap: wrap;
  gap: 0 12px;
}
.interval-tracking :deep(.el-form-item) {
  margin-right: 0;
}
.interval-tracking :deep(.el-date-editor) {
  width: 170px;
}
.analysis-scope {
  padding: 10px 12px;
  background: var(--el-fill-color-light);
  border-radius: 6px;
}
.environment-original:has(h4) {
  margin-top: 22px;
  padding: 20px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
}
.reference-links :deep(.el-button) {
  overflow-wrap: anywhere;
  max-width: 100%;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 480px;
  overflow: auto;
  padding: 16px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-regular);
  font-size: 12px;
  line-height: 1.7;
}
:deep(.el-pagination) {
  flex-wrap: wrap;
  margin: 16px 0;
}
:deep(.el-alert) {
  margin: 12px 0;
}
:deep(.el-collapse-item__header) {
  font-weight: 500;
  line-height: 1.6;
  height: auto;
  min-height: 48px;
}
.technical-evidence {
  margin-top: 26px;
}
@media (max-width: 700px) {
  .runtime-detail :deep(.el-card__body) {
    padding: 16px 12px;
  }
  .identity-summary :deep(.el-descriptions__body),
  .identity-summary :deep(tbody) {
    display: block;
  }
  .identity-summary :deep(tr) {
    display: grid;
    grid-template-columns: 95px minmax(0, 1fr);
  }
  .identity-summary :deep(.el-descriptions__label) {
    width: auto;
  }
  .identity-summary :deep(.el-descriptions__cell) {
    display: block;
  }
  .identity-summary :deep(.el-descriptions__cell) {
    padding: 8px 6px;
    font-size: 12px;
  }
  .record-lookup :deep(.el-form-item) {
    width: 100%;
  }
  .record-lookup :deep(.el-form-item__content) {
    min-width: 0;
  }
  .record-lookup :deep(.el-select),
  .record-lookup :deep(.el-input) {
    width: 100%;
  }
  .configuration,
  .environment-original:has(h4) {
    padding: 14px 10px;
  }
}
</style>
