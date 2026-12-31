<template>
  <section class="account-overview" data-testid="account-overview">
    <div class="metrics-grid">
      <article class="metric metric-primary">
        <span>日终总资产 <small>元</small></span
        ><strong>{{ formatMoney(validSnapshot?.totalAssets) }}</strong
        ><small>{{ snapshotCaption }}</small>
      </article>
      <article class="metric">
        <span>当前可用资金 <small>元</small></span
        ><strong>{{ formatMoney(account.available) }}</strong
        ><small
          >现金 {{ formatMoney(account.cash) }} · 冻结 {{ formatMoney(account.frozen) }}</small
        >
      </article>
      <article class="metric">
        <span>已保存单位净值</span><strong>{{ formatNav(lastPoint?.nav) }}</strong
        ><small>{{
          lastPoint
            ? `${lastPoint.tradeDate} · 净值段 ${lastPoint.segment}`
            : '尚无有效的已保存净值'
        }}</small>
      </article>
      <article class="metric">
        <span>已保存区间收益</span
        ><strong :class="pnlClass(trustedResult?.summary.intervalReturn)">{{
          formatRatio(
            trustedResult?.summary.status === 'AVAILABLE'
              ? trustedResult.summary.intervalReturn
              : null,
          )
        }}</strong
        ><small>{{ returnCaption }}</small>
      </article>
    </div>
    <div class="overview-grid">
      <div class="trend-region">
        <div class="section-heading">
          <div>
            <h3>账户表现</h3>
            <p>{{ returnCaption }} · 最近一次保存结果</p>
          </div>
          <el-button link type="primary" @click="emit('navigate', 'returns')"
            >收益分析 <el-icon><ArrowRight /></el-icon
          ></el-button>
        </div>
        <el-alert v-if="returnError" :title="returnError" type="error" :closable="false" />
        <div v-loading="returnLoading">
          <AccountReturnCharts v-if="trustedResult" :result="trustedResult" compact />
          <el-empty
            v-else
            :description="
              returnRecord?.status === 'STALE'
                ? '保存依据已变化，请到收益分析显式重算'
                : '尚无可用的已保存收益结果'
            "
            :image-size="70"
            ><el-button @click="emit('navigate', 'returns')">查看收益分析</el-button></el-empty
          >
        </div>
      </div>
      <aside class="surface composition-region" v-loading="snapshotLoading">
        <div class="section-heading">
          <div>
            <h3>日终资产构成</h3>
            <p>{{ snapshotCaption }}</p>
          </div>
        </div>
        <el-alert v-if="snapshotError" :title="snapshotError" type="error" :closable="false" />
        <template v-if="validSnapshot && Number(validSnapshot.totalAssets) > 0">
          <TargetEcharts :option="compositionOption" height="230px" />
          <div class="composition-legend">
            <span
              ><i class="cash-dot" />现金<strong>{{
                formatMoney(validSnapshot.cash)
              }}</strong></span
            ><span
              ><i class="stock-dot" />证券<strong>{{
                formatMoney(validSnapshot.marketValue)
              }}</strong></span
            >
          </div>
        </template>
        <el-empty
          v-else
          :description="snapshot ? '无有效正资产构成，暂不展示占比' : '尚未形成日终快照'"
          :image-size="64"
        />
      </aside>
      <div class="surface holdings-region">
        <div class="section-heading">
          <div>
            <h3>日终持仓摘录</h3>
            <p>
              {{
                validSnapshot
                  ? `${validSnapshot.tradeDate} · 最多展示 5 项，按证券代码排列`
                  : '有效日终的持仓事实'
              }}
            </p>
          </div>
          <el-button link type="primary" @click="emit('navigate', 'trading')"
            >查看当前持仓 <el-icon><ArrowRight /></el-icon
          ></el-button>
        </div>
        <el-table
          v-if="snapshotDetail && validSnapshot"
          :data="snapshotDetail.positions.slice(0, 5)"
          row-key="assetCode"
          empty-text="该日终无证券持仓"
        >
          <el-table-column label="证券" min-width="155"
            ><template #default="{ row }"
              ><strong>{{ row.assetName }}</strong>
              <div class="secondary">{{ row.assetCode }}</div></template
            ></el-table-column
          >
          <el-table-column label="持仓数量" min-width="110" align="right"
            ><template #default="{ row }">{{
              formatQuantity(row.quantity)
            }}</template></el-table-column
          >
          <el-table-column label="市值（元）" min-width="130" align="right"
            ><template #default="{ row }">{{
              formatMoney(row.marketValue)
            }}</template></el-table-column
          >
          <el-table-column prop="sourceDate" label="价格日期" width="115" />
        </el-table>
        <el-empty
          v-else
          :description="
            snapshotError ? '日终明细读取失败，可刷新重试' : '尚无有效日终持仓，当前持仓可独立查询'
          "
          :image-size="56"
        />
      </div>
      <aside class="surface status-region">
        <div class="section-heading">
          <h3>账户状态</h3>
          <el-tag :type="hasWarning ? 'warning' : 'info'" size="small">{{
            hasWarning ? '需要关注' : '状态摘要'
          }}</el-tag>
        </div>
        <dl class="status-list">
          <div>
            <dt>证券同步</dt>
            <dd :class="{ warning: account.securitiesDiagnostic }">
              {{ account.securitiesDiagnostic || '暂无同步异常提示' }}
            </dd>
          </div>
          <div>
            <dt>资金对账</dt>
            <dd>
              {{
                reconciliationError
                  ? '读取失败，请刷新重试'
                  : reconciliation
                  ? reconciliation.consistent
                    ? '余额与流水一致'
                    : '余额与流水不一致'
                  : '正在核对'
              }}
            </dd>
          </div>
          <div>
            <dt>最新日终</dt>
            <dd>{{ snapshotCaption }}</dd>
          </div>
          <div>
            <dt>收益依据</dt>
            <dd>
              {{
                returnError
                  ? '读取失败'
                  : returnRecord
                  ? returnRecord.status === 'STALE'
                    ? '已变化，待显式重算'
                    : '原引用未变化；可用性按结果显示'
                  : '尚无保存记录'
              }}
            </dd>
          </div>
          <div v-if="account.managementMode === 'STRATEGY'">
            <dt>策略运行</dt>
            <dd>
              {{
                strategyError || (binding?.instance ? binding.instance.status : '尚未建立运行实例')
              }}
            </dd>
          </div>
        </dl>
        <p class="footnote">待处理委托与方案请在对应工作区查询；此处不以分页记录推算全账户数量。</p>
      </aside>
    </div>
    <p class="footnote">
      当前资金按账户账务展示；资产构成及持仓摘录取同一日终，净值和收益取标明区间的已保存结果。
    </p>
  </section>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { ArrowRight } from '@element-plus/icons-vue';
import type { EChartsOption } from 'echarts';
import TargetEcharts from '/@/components/common/TargetEcharts.vue';
import AccountReturnCharts from './AccountReturnCharts.vue';
import { readReturnResult, pnlClass } from '/@/utils/accountPresentation';
import { formatMoney, formatNav, formatQuantity, formatRatio } from '/@/utils/investmentDisplay';
import {
  getAccountSnapshots,
  getAccountSnapshot,
  getAccountReturns,
  getAccountReturn,
} from '/@/api/account/accountApi';
import { getDailyBinding } from '/@/api/account/strategyRuntimeApi';
import type { DailyBinding } from '/@/api/account/strategyRuntimeApi';
import type {
  AccountView,
  AccountReconciliationView,
  AccountReturnView,
  AccountSnapshotView,
} from '/@/types/account';

const props = defineProps<{
  account: AccountView;
  reconciliation: AccountReconciliationView | null;
  reconciliationError: string;
  refreshToken: number;
}>();
const emit = defineEmits<{ (e: 'navigate', tab: string): void }>();
const snapshot = ref<AccountSnapshotView | null>(null);
const snapshotDetail = ref<AccountSnapshotView | null>(null);
const returnRecord = ref<AccountReturnView | null>(null);
const snapshotError = ref('');
const returnError = ref('');
const snapshotLoading = ref(false);
const returnLoading = ref(false);
const binding = ref<DailyBinding | null>(null);
const strategyError = ref('');
let generation = 0;
const validSnapshot = computed(() =>
  !snapshotLoading.value && !snapshotError.value && snapshot.value?.status === 'VALID'
    ? snapshot.value
    : null,
);
const result = computed(() => readReturnResult(returnRecord.value?.resultJson));
const trustedResult = computed(() =>
  !returnLoading.value && !returnError.value && returnRecord.value?.status === 'CURRENT'
    ? result.value
    : null,
);
const lastPoint = computed(() => {
  const points = trustedResult.value?.points || [];
  const endpoint = points.find((p) => p.tradeDate === returnRecord.value?.endDate);
  return endpoint?.status === 'VALID' ? endpoint : null;
});
const snapshotCaption = computed(() =>
  snapshotError.value
    ? '日终读取失败'
    : snapshotLoading.value
    ? '正在读取日终'
    : snapshot.value
    ? `${snapshot.value.tradeDate} · 修订 ${snapshot.value.revision} · ${
        { VALID: '有效', INVALIDATED: '待复核', SUPERSEDED: '已有后续修订' }[snapshot.value.status]
      }`
    : '尚无日终快照',
);
const returnCaption = computed(() =>
  returnError.value
    ? '收益读取失败'
    : returnRecord.value
    ? `${returnRecord.value.startDate} 至 ${returnRecord.value.endDate}`
    : '尚无已保存区间',
);
const hasWarning = computed(
  () =>
    !!props.account.securitiesDiagnostic ||
    !!props.reconciliationError ||
    props.reconciliation?.consistent === false ||
    !!snapshotError.value ||
    !!returnError.value ||
    snapshot.value?.status === 'INVALIDATED' ||
    returnRecord.value?.status === 'STALE' ||
    !!strategyError.value,
);
const compositionOption = computed<EChartsOption>(() => ({
  color: ['#3e78dd', '#24aaa1'],
  tooltip: {
    trigger: 'item',
    formatter: (p: any) => `${p.name}：${formatMoney(p.value)} 元（${p.percent}%）`,
  },
  series: [
    {
      type: 'pie',
      radius: ['58%', '78%'],
      center: ['50%', '48%'],
      label: { show: false },
      data: [
        { name: '现金', value: Number(validSnapshot.value?.cash) },
        { name: '证券', value: Number(validSnapshot.value?.marketValue) },
      ],
    },
  ],
}));

/** 摘要只做原读，三个数据源独立失败；不扫描分页伪造“最新有效”结论。 */
async function load() {
  const token = ++generation;
  const id = props.account.id;
  snapshotLoading.value = true;
  returnLoading.value = true;
  snapshotError.value = '';
  returnError.value = '';
  strategyError.value = '';
  await Promise.allSettled([
    (async () => {
      try {
        const page = await getAccountSnapshots(id);
        if (token !== generation) return;
        snapshot.value = page.records[0] || null;
        snapshotDetail.value = null;
        if (snapshot.value?.status === 'VALID') {
          const detail = await getAccountSnapshot(id, snapshot.value.id);
          if (token === generation) {
            snapshot.value = detail;
            snapshotDetail.value = detail;
          }
        }
      } catch (e) {
        if (token === generation) snapshotError.value = errorMessage(e);
      } finally {
        if (token === generation) snapshotLoading.value = false;
      }
    })(),
    (async () => {
      try {
        const page = await getAccountReturns(id);
        const record = page.records[0];
        const detail = record ? await getAccountReturn(id, record.id) : null;
        if (token !== generation) return;
        returnRecord.value = detail;
        if (detail && !readReturnResult(detail.resultJson))
          returnError.value = '已保存收益格式不可识别，请查看原计算依据';
      } catch (e) {
        if (token === generation) returnError.value = errorMessage(e);
      } finally {
        if (token === generation) returnLoading.value = false;
      }
    })(),
    (async () => {
      if (props.account.managementMode !== 'STRATEGY') {
        binding.value = null;
        return;
      }
      try {
        const value = await getDailyBinding(id);
        if (token === generation) binding.value = value;
      } catch (e) {
        if (token === generation) strategyError.value = errorMessage(e);
      }
    })(),
  ]);
}
function errorMessage(e: unknown) {
  return e instanceof Error ? e.message : '读取失败，请刷新重试';
}
watch(
  () => [props.account.id, props.refreshToken],
  () => {
    void load();
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  generation++;
});
</script>

<style scoped>
.account-overview {
  display: grid;
  gap: 22px;
}
.metrics-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}
.metric {
  padding: 22px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  display: flex;
  flex-direction: column;
  gap: 14px;
  background: var(--el-bg-color);
  min-width: 0;
}
.metric-primary {
  background: linear-gradient(120deg, #edf4ff, #f8fbff);
  border-color: #d5e4fa;
}
.metric > span {
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.metric strong {
  font-size: clamp(22px, 2vw, 30px);
  letter-spacing: -0.5px;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
.metric small {
  font-size: 11px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}
.overview-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.8fr) minmax(280px, 1fr);
  gap: 20px;
}
.surface {
  padding: 20px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  background: var(--el-bg-color);
  min-width: 0;
}
.trend-region {
  min-width: 0;
}
.section-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}
h3 {
  margin: 0;
  font-size: 16px;
}
p {
  margin: 6px 0 0;
}
.section-heading p,
.secondary {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.composition-legend {
  display: grid;
  gap: 12px;
  font-size: 13px;
}
.composition-legend span {
  display: flex;
  align-items: center;
  gap: 8px;
}
.composition-legend strong {
  margin-left: auto;
  font-variant-numeric: tabular-nums;
}
i {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}
.cash-dot {
  background: #3e78dd;
}
.stock-dot {
  background: #24aaa1;
}
.status-list {
  margin: 0;
  font-size: 13px;
}
.status-list div {
  display: grid;
  grid-template-columns: 70px 1fr;
  gap: 12px;
  padding: 12px 0;
  border-bottom: 1px solid var(--el-border-color-extra-light);
}
dt {
  color: var(--el-text-color-secondary);
}
dd {
  margin: 0;
  line-height: 1.6;
  overflow-wrap: anywhere;
}
.footnote {
  font-size: 12px;
  line-height: 1.7;
  color: var(--el-text-color-secondary);
}
.warning {
  color: var(--el-color-warning);
}
.gain {
  color: #d44848;
}
.loss {
  color: #21936a;
}
@media (max-width: 1100px) {
  .metrics-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .overview-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}
@media (max-width: 560px) {
  .metrics-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .metric {
    padding: 18px;
  }
}
</style>
