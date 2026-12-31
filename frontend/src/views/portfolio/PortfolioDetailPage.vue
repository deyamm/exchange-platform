<template>
  <div class="portfolio-detail">
    <el-card
      v-loading="loading"
      :class="{ 'account-detail-card': portfolio?.source === 'ACCOUNT' }"
    >
      <template v-if="portfolio">
        <div class="heading">
          <div>
            <h2>{{ portfolio.name }}</h2>
            <span>
              {{ portfolio.code }} ·
              {{
                portfolio.status === 'ENABLED'
                  ? '账户启用'
                  : portfolio.status === 'DISABLED'
                  ? '账户停用'
                  : portfolio.status === 'DRAFT'
                  ? '未发布'
                  : portfolio.status === 'PUBLISHED'
                  ? '已发布'
                  : '已归档'
              }}
            </span>
          </div>
          <div class="heading-actions">
            <el-button type="primary" @click="router.push('/portfolio')">返回列表</el-button>
            <el-button v-if="manualPortfolio" @click="draftOpen = true">编辑草稿</el-button>
            <el-button v-if="portfolio.source === 'INDEPENDENT'" @click="configurationsOpen = true"
              >配置历史</el-button
            >
          </div>
        </div>
        <div v-if="portfolio.source === 'ACCOUNT'" class="account-meta">
          <el-tag effect="plain">账户组合</el-tag>
          <span>{{ portfolio.portfolioType === 'STRATEGY' ? '策略管理' : '手动管理' }}</span>
          <span>股票 · 现金</span>
          <span>持仓 {{ portfolio.memberCount }} 只</span>
          <span
            >基准
            {{
              portfolio.benchmark
                ? `${portfolio.benchmark.targetCode} ${portfolio.benchmark.targetName}`
                : '未设置'
            }}</span
          >
          <p v-if="portfolio.description">{{ portfolio.description }}</p>
        </div>
        <el-descriptions v-else :column="3" border>
          <el-descriptions-item label="组合类型">{{
            portfolio.portfolioType === 'STRATEGY' ? '策略' : '自定义'
          }}</el-descriptions-item>
          <el-descriptions-item label="组合来源">{{
            portfolio.source === 'ACCOUNT' ? '账户' : '独立'
          }}</el-descriptions-item>
          <el-descriptions-item label="资产类别">
            {{ portfolio.assetTypes.map(targetTypeText).join('、') || '不限定' }}
          </el-descriptions-item>
          <el-descriptions-item label="组合模式">
            {{
              portfolio.calculationProperty === 'TRADABLE'
                ? '可交易组合（含现金）'
                : portfolio.calculationProperty === 'INDEX'
                ? '指数组合（不含现金）'
                : '尚未确定'
            }}
          </el-descriptions-item>
          <el-descriptions-item label="基准">
            {{
              portfolio.benchmark
                ? `${portfolio.benchmark.targetCode} ${portfolio.benchmark.targetName}`
                : '未设置'
            }}
          </el-descriptions-item>
          <el-descriptions-item label="成员数量">{{ portfolio.memberCount }}</el-descriptions-item>
          <el-descriptions-item label="最新净值日期">
            {{ portfolio.latestNavDate || '暂无' }}
          </el-descriptions-item>
          <el-descriptions-item :label="portfolio.source === 'ACCOUNT' ? '账户净值' : '组合净值'">
            {{
              portfolio.netValue == null
                ? portfolio.valuationUnavailableReason
                : formatNav(portfolio.netValue)
            }}
          </el-descriptions-item>
          <el-descriptions-item label="说明" :span="3">
            {{ portfolio.description || '暂无说明' }}
          </el-descriptions-item>
        </el-descriptions>
        <section
          v-if="portfolio.source === 'INDEPENDENT' && portfolio.portfolioType === 'STRATEGY'"
          class="fixed-strategy"
        >
          <h3>固定策略 {{ portfolio.strategyVersion }}（只读）</h3>
          <p>策略版本ID：{{ portfolio.strategyVersionId }}</p>
          <el-alert
            :title="strategy?.diagnostic || '正在读取策略配置'"
            type="info"
            :closable="false"
          />
          <template v-if="strategy">
            <p>
              构建模式：{{ strategyMode }}；继承类别：{{
                portfolio.assetTypes.map(targetTypeText).join('、')
              }}
            </p>
            <el-collapse
              ><el-collapse-item title="固定策略配置（只读）" name="fixed">
                <pre>{{ JSON.stringify(strategy.fixed.snapshot, null, 2) }}</pre>
              </el-collapse-item></el-collapse
            >
          </template>
          <el-alert v-if="strategyError" :title="strategyError" type="error" :closable="false" />
        </section>
        <PortfolioStrategyRuntime
          v-if="portfolio.source === 'INDEPENDENT' && portfolio.portfolioType === 'STRATEGY'"
          :key="`${portfolio.id}-runtime`"
          :portfolio-id="portfolio.id"
          :archived="portfolio.status === 'ARCHIVED'"
          :events="strategyEvents"
          @changed="refreshMaster"
        />
        <el-dialog
          v-if="manualPortfolio"
          v-model="draftOpen"
          title="编辑组合草稿"
          width="min(1180px, 95vw)"
          :close-on-click-modal="false"
        >
          <PortfolioDraftEditor
            :key="portfolio.id"
            :portfolio-id="portfolio.id"
            :initial-asset-types="memberAssetTypes"
            :editable="portfolio.capabilities.canEdit"
            :master-version="portfolio.version"
            :latest-snapshot="latestSnapshot"
            :active="draftOpen"
            @dirty-change="draftDirty = $event"
            @saved="refreshMaster"
          />
        </el-dialog>
        <el-drawer v-model="configurationsOpen" title="配置历史" size="min(960px, 95vw)">
          <PortfolioConfigurations
            v-if="portfolio.source === 'INDEPENDENT'"
            :strategy="portfolio.portfolioType === 'STRATEGY'"
            :key="`${portfolio.id}-configurations`"
            :portfolio-id="portfolio.id"
            :master-version="portfolio.version"
            :editable="manualPortfolio && portfolio.capabilities.canEdit"
            :draft-dirty="draftDirty"
            :active="configurationsOpen"
            :latest-snapshot="latestSnapshot"
            @changed="refreshMaster"
          />
        </el-drawer>
        <AccountPortfolio
          v-if="portfolio.source === 'ACCOUNT' && portfolio.accountId"
          :key="portfolio.id"
          :portfolio-id="portfolio.id"
          :account-id="portfolio.accountId"
          @changed="refreshMaster"
        />
        <el-alert
          v-if="
            portfolio.source === 'INDEPENDENT' &&
            !portfolio.capabilities.canEdit &&
            portfolio.portfolioType === 'CUSTOM'
          "
          class="empty"
          type="info"
          :closable="false"
          title="当前组合已归档，草稿配置只读。"
        />
        <el-tabs
          v-if="portfolio.source === 'INDEPENDENT'"
          v-model="activeTab"
          class="portfolio-tabs"
        >
          <el-tab-pane label="组合估值" name="valuations">
            <PortfolioValuations
              :key="`${portfolio.id}-valuations`"
              :portfolio-id="portfolio.id"
              @latest="latestSnapshot = $event"
              @changed="refreshMaster"
            />
          </el-tab-pane>
          <el-tab-pane label="组合表现" name="performance" lazy>
            <PortfolioPerformance
              :key="`${portfolio.id}-performance`"
              :portfolio-id="portfolio.id"
              :latest-date="latestSnapshot?.tradeDate || portfolio.latestNavDate"
            />
          </el-tab-pane>
          <el-tab-pane label="组合结构" name="structure">
            <PortfolioStructure
              :key="`${portfolio.id}-structure`"
              :portfolio-id="portfolio.id"
              :latest-date="latestSnapshot?.tradeDate || portfolio.latestNavDate"
            />
          </el-tab-pane>
        </el-tabs>
        <el-alert v-if="error" type="error" :closable="false" :title="error" />
      </template>
      <el-alert v-else-if="error" type="error" :closable="false" :title="error" />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue';
import { targetTypeText } from '/@/utils/marketUtils';
import { formatNav } from '/@/utils/investmentDisplay';
import { useRoute, useRouter } from 'vue-router';
import { getPortfolio, getPortfolioStrategy } from '/@/api/portfolio/portfolioApi';
import type { PortfolioView, PortfolioStrategyView } from '/@/types/portfolio';
import AccountPortfolio from './AccountPortfolio.vue';
import PortfolioDraftEditor from './PortfolioDraftEditor.vue';
import PortfolioStrategyRuntime from './PortfolioStrategyRuntime.vue';
import PortfolioConfigurations from './PortfolioConfigurations.vue';
import PortfolioValuations from './PortfolioValuations.vue';
import PortfolioStructure from './PortfolioStructure.vue';
import PortfolioPerformance from './PortfolioPerformance.vue';
import type { PortfolioSnapshot } from '/@/types/portfolio';

/** 稳定身份详情只展示真实主档及明确缺失的后续事实。 */
const route = useRoute();
const router = useRouter();
const portfolio = ref<PortfolioView | null>(null);
const loading = ref(false);
const error = ref('');
const strategy = ref<PortfolioStrategyView | null>(null);
const strategyError = ref('');
const strategyEvents = computed(() => {
  const effective = strategy.value?.fixed.snapshot.effective;
  if (!effective || typeof effective !== 'object' || !('events' in effective)) return [];
  const events = effective.events;
  return events && typeof events === 'object' ? Object.keys(events) : [];
});
const strategyMode = computed(() => {
  const raw = strategy.value?.fixed.snapshot.raw;
  return raw && typeof raw === 'object' && 'mode' in raw ? raw.mode : '未知';
});
const activeTab = ref('valuations');
const draftDirty = ref(false);
const draftOpen = ref(false);
const configurationsOpen = ref(false);
const manualPortfolio = computed(
  () => portfolio.value?.source === 'INDEPENDENT' && portfolio.value.portfolioType === 'CUSTOM',
);
const latestSnapshot = ref<PortfolioSnapshot | null>(null);
const memberAssetTypes = computed(() =>
  (portfolio.value?.fixedAssetType
    ? [portfolio.value.fixedAssetType]
    : portfolio.value?.assetTypes || []
  ).filter((type): type is 'STOCK' | 'INDEX' => type === 'STOCK' || type === 'INDEX'),
);
let serial = 0;

/** 按稳定身份隔离详情请求，切换目标后旧响应不覆盖新页面。 */
async function load() {
  const current = ++serial;
  activeTab.value = 'structure';
  loading.value = true;
  portfolio.value = null;
  strategy.value = null;
  strategyError.value = '';
  latestSnapshot.value = null;
  draftOpen.value = false;
  configurationsOpen.value = false;
  draftDirty.value = false;
  error.value = '';
  try {
    const result = await getPortfolio(String(route.params.id));
    if (current !== serial) return;
    portfolio.value = result;
    if (result.source === 'INDEPENDENT' && result.portfolioType === 'STRATEGY') {
      try {
        const fixed = await getPortfolioStrategy(result.id);
        if (current === serial) strategy.value = fixed;
      } catch (failure) {
        if (current === serial)
          strategyError.value = failure instanceof Error ? failure.message : '策略版本读取失败';
      }
    }
  } catch (failure) {
    if (current === serial)
      error.value = failure instanceof Error ? failure.message : '组合详情加载失败';
  } finally {
    if (current === serial) loading.value = false;
  }
}

/** 保存成员后只刷新主档摘要，保留编辑器的独立副本。 */
async function refreshMaster() {
  const current = serial;
  try {
    const result = await getPortfolio(String(route.params.id));
    if (current === serial) portfolio.value = result;
  } catch (failure) {
    if (current === serial)
      error.value = failure instanceof Error ? failure.message : '组合摘要刷新失败';
  }
}

watch(
  () => route.params.id,
  () => {
    void load();
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  serial++;
});
</script>

<style scoped>
.portfolio-detail {
  padding: 18px;
}

.heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 14px 0 22px;
}

.heading h2 {
  margin: 0 0 6px;
}

.heading-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
}
.heading-actions :deep(.el-button + .el-button) {
  margin-left: 0;
}

.heading span {
  color: var(--el-text-color-secondary);
}

pre {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.empty {
  margin-top: 18px;
}

.portfolio-tabs {
  margin-top: 24px;
}

.portfolio-tabs :deep(.el-tabs__item) {
  font-size: 15px;
  font-weight: 500;
}

.portfolio-tabs :deep(.portfolio-structure),
.portfolio-tabs :deep(.performance),
.portfolio-tabs :deep(.valuations) {
  margin-top: 0;
}

.account-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px 22px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}

.account-meta p {
  flex-basis: 100%;
  margin: 0;
  overflow-wrap: anywhere;
}

.account-detail-card .heading {
  align-items: flex-start;
  gap: 16px;
  flex-wrap: wrap;
}
</style>
