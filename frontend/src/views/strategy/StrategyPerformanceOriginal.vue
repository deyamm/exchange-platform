<template>
  <section v-if="isAnalysis" class="performance-original">
    <h4>原区间表现及适用贡献</h4>
    <p>
      来源 {{ evidence.basis }} · {{ data.fromDate || environment.startDate || '未知起日' }} 至
      {{ data.toDate || environment.endDate || '未知止日' }}
    </p>
    <p>{{ ownership }}；状态为原分析保存时状态，当前是否失效须以所属原事实查询为准。</p>
    <p>
      原状态 {{ result.sourceStatus || data.status || weighted.status || '见原指标' }}；{{
        result.sourceDiagnostic || data.diagnostic || weighted.diagnostic || '无额外诊断'
      }}
    </p>
    <p>收益起点：{{ origin }}；无风险配置 {{ rules.riskFreeConfigId || '未配置/见完整原依据' }}</p>
    <el-table :data="metrics" row-key="key" empty-text="原分析没有可用指标，见原失败/取消诊断">
      <el-table-column prop="group" label="口径" />
      <el-table-column prop="label" label="指标" />
      <el-table-column prop="status" label="原状态" />
      <el-table-column prop="value" label="数值" />
      <el-table-column prop="reason" label="不可用原因" />
    </el-table>
    <p>
      原基准 {{ benchmark.code || '未配置/未留存' }} · {{ benchmark.status || 'UNKNOWN' }} ·
      {{ benchmark.returnBasis || '口径未知/见原依据' }}；{{
        benchmark.diagnostic || '共同日期及原比较见下方'
      }}
    </p>
    <el-collapse>
      <el-collapse-item title="基准共同日期、起点及原比较">
        <pre>{{ pretty(benchmark) }}</pre>
      </el-collapse-item>
      <el-collapse-item title="原收益起点、样本及计算规则">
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
          ? '账户原币种金额'
          : evidence.kind === 'PORTFOLIO_ANALYSIS'
          ? '理论收益比率'
          : 'B原交易统计；未提供成分贡献时不推算'
      }}；{{ contributions.status || 'NOT_PROVIDED' }} ·
      {{ contributions.reason || '核对值及保留范围见原依据' }}
    </p>
    <el-table :data="memberPage" row-key="assetCode" empty-text="原结果未提供成分贡献">
      <el-table-column prop="assetCode" label="成分（含区间退出）" />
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
        label="投资净现金"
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
      <el-collapse-item title="原贡献核对、费用/现金/外部资金流及分类依据">
        <pre>{{ pretty(reconciliation) }}</pre>
      </el-collapse-item>
    </el-collapse>
  </section>
</template>

<script setup lang="ts">
import { formatMoney, formatDecimal, formatRatio, formatNav } from '/@/utils/investmentDisplay';
import { computed, ref, watch } from 'vue';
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
    ? '整个理论组合区间，可能跨配置；不代表单决策归因'
    : props.evidence.kind === 'ACCOUNT_ANALYSIS'
    ? '整个日常账户区间，可能跨绑定/外部资金流；不代表单决策归因'
    : '精确B任务/尝试区间；与当前或其他尝试结果分开',
);
const origin = computed(() =>
  props.evidence.kind === 'PORTFOLIO_ANALYSIS'
    ? `首日前收至止日日终 · ${rules.value.baselineDate ?? '原初始1.0'} · 原净值 ${
        rules.value.baselineNetValue == null
          ? '见完整原依据'
          : formatNav(String(rules.value.baselineNetValue))
      }`
    : '起止日终/原INITIAL起点按所属H/B原规则，不与P前收收益直接排名',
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
        status: metric.status || 'UNKNOWN',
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
pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
</style>
