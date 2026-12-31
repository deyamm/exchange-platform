<template>
  <div class="return-charts">
    <div class="chart-panel">
      <div class="chart-heading">
        <h4>账户净值走势</h4>
        <span>日终净值 · 缺口与不同净值段保留断点</span>
      </div>
      <TargetEcharts
        v-if="hasNav"
        :option="navOption"
        :height="compact ? '250px' : '300px'"
        data-testid="return-chart"
      />
      <el-empty v-else description="该结果没有可绘制的有效净值" :image-size="64" />
    </div>
    <div v-if="!compact" class="chart-panel">
      <div class="chart-heading">
        <h4>基准比较</h4>
        <span>共同有效区间 · 同起点归一为 1</span>
      </div>
      <template v-if="result.benchmark.status === 'AVAILABLE'">
        <p>
          {{ result.benchmark.name }} · {{ result.benchmark.code }} ·
          {{ result.benchmark.seriesType }} / {{ result.benchmark.returnBasis }}
        </p>
        <p>
          共同有效日期 {{ result.benchmark.commonDates[0] }} 至
          {{ result.benchmark.commonDates[result.benchmark.commonDates.length - 1] }}，共
          {{ result.benchmark.commonDates.length }} 日。
        </p>
        <div class="comparison-metrics">
          <span
            >账户 <strong>{{ formatRatio(result.benchmark.accountReturn) }}</strong></span
          >
          <span
            >基准 <strong>{{ formatRatio(result.benchmark.benchmarkReturn) }}</strong></span
          >
          <span
            >超额 <strong>{{ formatRatio(result.benchmark.excessReturn) }}</strong></span
          >
        </div>
        <TargetEcharts :option="benchmarkOption" height="280px" />
      </template>
      <el-empty
        v-else
        :description="result.benchmark.diagnostic || '基准比较不可用'"
        :image-size="64"
        data-testid="return-benchmark-diagnostic"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import type { EChartsOption } from 'echarts';
import TargetEcharts from '/@/components/common/TargetEcharts.vue';
import type { AccountReturnResult } from '/@/types/account';
import { formatNav, formatRatio } from '/@/utils/investmentDisplay';

const props = defineProps<{ result: AccountReturnResult; compact?: boolean }>();
const hasNav = computed(() =>
  props.result.points.some((p) => p.status === 'VALID' && p.nav !== null),
);
const axis = {
  type: 'value' as const,
  scale: true,
  axisLabel: { formatter: (v: number) => formatNav(v) },
  splitLine: { lineStyle: { color: '#edf1f6' } },
};
const base = {
  grid: { left: 64, right: 24, top: 36, bottom: 38, containLabel: true },
  tooltip: { trigger: 'axis' as const, valueFormatter: (v: unknown) => formatNav(String(v)) },
  legend: { type: 'scroll' as const },
};
/** Number仅用于绘图坐标；收益与账务正式值直接展示服务端十进制文本。 */
const navOption = computed<EChartsOption>(() => {
  const points = [...props.result.points].sort((a, b) => a.tradeDate.localeCompare(b.tradeDate));
  const blocks = [...new Set(points.map((p) => p.block).filter((b): b is number => b !== null))];
  return {
    ...base,
    color: ['#3874dd', '#16a5a0', '#b58a43'],
    xAxis: {
      type: 'category',
      boundaryGap: false,
      axisLabel: { hideOverlap: true, showMaxLabel: true },
      data: points.map((p) => p.tradeDate),
    },
    yAxis: axis,
    series: blocks.map((block) => ({
      name: `有效区间 ${block}`,
      type: 'line',
      showSymbol: points.length < 15,
      symbolSize: 5,
      connectNulls: false,
      data: points.map((p) =>
        p.block === block && p.status === 'VALID' && p.nav !== null ? Number(p.nav) : null,
      ),
    })),
  };
});
const benchmarkOption = computed<EChartsOption>(() => {
  const points = [...props.result.benchmark.points].sort((a, b) =>
    a.tradeDate.localeCompare(b.tradeDate),
  );
  return {
    ...base,
    color: ['#3874dd', '#e7a849'],
    xAxis: {
      type: 'category',
      boundaryGap: false,
      axisLabel: { hideOverlap: true, showMaxLabel: true },
      data: points.map((p) => p.tradeDate),
    },
    yAxis: axis,
    series: [
      { name: '账户（共同区间）', type: 'line', data: points.map((p) => Number(p.accountNav)) },
      { name: '基准', type: 'line', data: points.map((p) => Number(p.benchmarkNav)) },
    ],
  };
});
</script>

<style scoped>
.return-charts {
  display: grid;
  gap: 18px;
}
.chart-panel {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  padding: 18px;
  min-width: 0;
  background: var(--el-bg-color);
}
.chart-heading {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  align-items: baseline;
}
h4,
p {
  margin: 0;
}
h4 {
  font-size: 15px;
}
p,
.chart-heading span {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  margin-top: 8px;
}
.comparison-metrics {
  display: flex;
  flex-wrap: wrap;
  gap: 28px;
  padding: 14px 0 2px;
  font-size: 13px;
}
.comparison-metrics strong {
  margin-left: 8px;
  font-variant-numeric: tabular-nums;
}
</style>
