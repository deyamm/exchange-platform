<template>
  <section v-if="isAnalysis" class="performance-original">
    <h4>区间表现与贡献</h4>
    <p>
      来源 {{ runtimeText(environmentLabel(evidence.basis)) }} ·
      {{ data.fromDate || environment.startDate || '开始日期未知' }} 至
      {{ data.toDate || environment.endDate || '结束日期未知' }}
    </p>
    <p>{{ ownership }}；此处显示分析保存时的状态，最新有效性请到对应页面查看。</p>
    <p>
      保存时状态
      {{
        statusLabel(String(result.sourceStatus || data.status || weighted.status || '见指标明细'))
      }}；{{ result.sourceDiagnostic || data.diagnostic || weighted.diagnostic || '无额外诊断' }}
    </p>
    <p>
      收益起点：{{ origin }}；无风险利率配置 {{ rules.riskFreeConfigId || '未配置，详见计算依据' }}
    </p>
    <el-table :data="metrics" row-key="key" empty-text="暂无可用指标，请查看失败或取消原因">
      <el-table-column prop="group" label="口径" />
      <el-table-column prop="label" label="指标" />
      <el-table-column prop="status" label="保存时状态" />
      <el-table-column prop="value" label="数值" />
      <el-table-column prop="reason" label="不可用原因" />
    </el-table>
    <p>
      比较基准 {{ benchmark.code || '未配置/未留存' }} ·
      {{ statusLabel(String(benchmark.status || 'UNKNOWN')) }} ·
      {{ benchmark.returnBasis || '口径未知，详见计算依据' }}；{{
        benchmark.diagnostic || '比较日期与结果见下方'
      }}
    </p>
    <el-collapse>
      <el-collapse-item title="基准比较日期与结果">
        <pre>{{ pretty(benchmark) }}</pre>
      </el-collapse-item>
      <el-collapse-item title="收益起点、样本与计算规则">
        <pre>{{
          pretty({
            rules,
            summary: result.summary,
            execution: result.execution,
            diagnostics: result.diagnostics,
          })
        }}</pre>
      </el-collapse-item>
    </el-collapse>
    <p>
      贡献单位：{{
        evidence.kind === 'ACCOUNT_ANALYSIS'
          ? '账户币种金额'
          : evidence.kind === 'PORTFOLIO_ANALYSIS'
          ? '理论收益比率'
          : '回测交易统计；未提供成分贡献时不推算'
      }}；{{ statusLabel(String(contributions.status || 'NOT_PROVIDED')) }} ·
      {{ contributions.reason || '核对值与统计范围见计算依据' }}
    </p>
    <el-table :data="memberPage" row-key="assetCode" empty-text="此分析未提供成分贡献">
      <el-table-column prop="assetCode" label="成分（含已退出）" />
      <el-table-column label="贡献"
        ><template #default="{ row }">{{
          evidence.kind === 'ACCOUNT_ANALYSIS'
            ? formatMoney(row.contribution)
            : formatRatio(row.contribution)
        }}</template></el-table-column
      >
      <el-table-column
        v-if="evidence.kind === 'ACCOUNT_ANALYSIS'"
        prop="beginValue"
        label="期初市值"
        ><template #default="{ row }">{{ formatMoney(row.beginValue) }}</template></el-table-column
      >
      <el-table-column v-if="evidence.kind === 'ACCOUNT_ANALYSIS'" prop="endValue" label="期末市值"
        ><template #default="{ row }">{{ formatMoney(row.endValue) }}</template></el-table-column
      >
      <el-table-column
        v-if="evidence.kind === 'ACCOUNT_ANALYSIS'"
        prop="netInvestmentCash"
        label="净投入资金"
        ><template #default="{ row }">{{
          formatMoney(row.netInvestmentCash)
        }}</template></el-table-column
      >
    </el-table>
    <el-pagination
      :current-page="page"
      :page-size="20"
      :total="members.length"
      layout="total, prev, pager, next"
      @current-change="page = $event"
    />
    <el-collapse>
      <el-collapse-item title="贡献核对、费用与资金流">
        <pre>{{ pretty(reconciliation) }}</pre>
      </el-collapse-item>
    </el-collapse>
  </section>
</template>

<script setup lang="ts">
import { formatMoney, formatDecimal, formatRatio, formatNav } from '/@/utils/investmentDisplay';
import { computed, ref, watch } from 'vue';
import { statusLabel, runtimeText, environmentLabel } from '/@/utils/strategyRuntimePresentation';
import type { RuntimeEnvironmentEvidence } from '/@/types/strategyRuntime';

const props = defineProps<{ evidence: RuntimeEnvironmentEvidence }>();
/** Only read saved owner fields; missing values stay unknown and Decimal text is preserved. */
function object(value: unknown): Record<string, unknown> {
  return value && typeof value === 'object' && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : {};
}
const isAnalysis = computed(() =>
  ['PORTFOLIO_ANALYSIS', 'ACCOUNT_ANALYSIS', 'BACKTEST_ANALYSIS'].includes(props.evidence.kind),
);
const data = computed(() => object(props.evidence.data));
const result = computed(() => object(data.value.result));
const weighted = computed(() => object(result.value.weighted));
const rules = computed(() => object(result.value.rules));
const environment = computed(() => object(object(rules.value.execution).environment));
const benchmark = computed(() => object(result.value.benchmark));
const contributions = computed(() => object(result.value.contributions));
const ownership = computed(() =>
  props.evidence.kind === 'PORTFOLIO_ANALYSIS'
    ? '覆盖整个组合区间，可能跨配置；不代表单次决策收益'
    : props.evidence.kind === 'ACCOUNT_ANALYSIS'
    ? '覆盖整个账户区间，可能跨策略或包含资金转入转出；不代表单次决策收益'
    : '对应回测任务和执行批次的区间结果',
);
const origin = computed(() =>
  props.evidence.kind === 'PORTFOLIO_ANALYSIS'
    ? `首日前收至止日日终 · ${rules.value.baselineDate ?? '初始净值 1.0'} · 基准净值 ${
        rules.value.baselineNetValue == null
          ? '见计算依据'
          : formatNav(String(rules.value.baselineNetValue))
      }`
    : '按账户或回测规则，以日终或初始状态为起点，与组合前收收益口径不同',
);
const labels: Record<string, string> = {
  intervalReturn: '区间收益',
  cumulativeReturn: '累计收益',
  annualizedReturn: '年化收益',
  maxDrawdown: '最大回撤',
  annualizedVolatility: '年化波动',
  sharpe: '夏普比率',
};
/** Metrics carry explicit availability; zero is rendered as the original text. */
const metrics = computed(() => {
  const groups =
    props.evidence.kind === 'PORTFOLIO_ANALYSIS'
      ? [
          ['理论加权', weighted.value.metrics],
          ['等权观察', object(result.value.equal).metrics],
        ]
      : [['实际/历史', result.value.metrics]];
  return groups.flatMap(([group, values]) =>
    Object.entries(object(values)).map(([key, value]) => {
      const metric = object(value);
      return {
        key: `${group}:${key}`,
        group,
        label: labels[key] || key,
        status: statusLabel(String(metric.status || 'UNKNOWN')),
        value:
          metric.value == null
            ? '未知'
            : key === 'sharpe'
            ? formatDecimal(String(metric.value))
            : formatRatio(String(metric.value)),
        reason: metric.reason ?? '',
      };
    }),
  );
});
const members = computed(() =>
  Array.isArray(contributions.value.members) ? contributions.value.members.map(object) : [],
);
const page = ref(1);
const memberPage = computed(() => members.value.slice((page.value - 1) * 20, page.value * 20));
const reconciliation = computed(() =>
  Object.fromEntries(
    Object.entries(contributions.value).filter(([key]) => !['members', 'days'].includes(key)),
  ),
);
/** New original identity resets local contribution pagination. */
watch(
  () => props.evidence.referenceId,
  () => {
    page.value = 1;
  },
);
/** Display saved structured evidence without numeric conversion. */
function pretty(value: unknown): string {
  return JSON.stringify(value ?? null, null, 2);
}
</script>

<style scoped>
.performance-original {
  margin-top: 20px;
  padding-top: 20px;
  border-top: 1px solid var(--el-border-color-lighter);
}
h4 {
  margin: 0 0 14px;
  color: var(--el-text-color-primary);
  font-size: 16px;
}
p {
  margin: 12px 0;
  line-height: 1.8;
  color: var(--el-text-color-secondary);
  font-size: 13px;
  overflow-wrap: anywhere;
}
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  max-height: 440px;
  overflow: auto;
  padding: 14px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  font-size: 12px;
  line-height: 1.7;
}
:deep(.el-table) {
  margin: 16px 0;
}
:deep(.el-pagination) {
  margin: 18px 0;
  flex-wrap: wrap;
}
:deep(.el-collapse-item__header) {
  height: auto;
  min-height: 48px;
  line-height: 1.6;
  font-weight: 500;
}
</style>
