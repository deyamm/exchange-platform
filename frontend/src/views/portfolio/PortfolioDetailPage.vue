<template>
  <div class="portfolio-detail">
    <el-card v-loading="loading">
      <el-button link @click="router.back()">返回列表</el-button>
      <template v-if="portfolio">
        <div class="heading">
          <div>
            <h2>{{ portfolio.name }}</h2>
            <span>
              {{ portfolio.code }} · {{ portfolio.status === 'DRAFT' ? '草稿' : '已归档' }}
            </span>
          </div>
          <el-button
            v-if="portfolio.capabilities.canEdit"
            type="primary"
            @click="edit"
          >编辑基础信息</el-button>
        </div>
        <el-descriptions :column="2" border>
          <el-descriptions-item label="组合类型">自定义</el-descriptions-item>
          <el-descriptions-item label="组合来源">独立</el-descriptions-item>
          <el-descriptions-item label="资产类别">
            {{ portfolio.assetTypes.join('、') || '不限定（计算属性未知）' }}
          </el-descriptions-item>
          <el-descriptions-item label="计算属性">
            {{ portfolio.calculationProperty || '未知' }}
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
          <el-descriptions-item label="理论净值">
            {{ portfolio.netValue ?? portfolio.valuationUnavailableReason }}
          </el-descriptions-item>
          <el-descriptions-item label="说明" :span="2">
            {{ portfolio.description || '暂无说明' }}
          </el-descriptions-item>
        </el-descriptions>
        <el-alert
          class="empty"
          type="info"
          :closable="false"
          title="当前为组合主档；草稿成员、发布配置和理论估值会在后续功能组中接入。"
        />
      </template>
      <el-alert v-else-if="error" type="error" :closable="false" :title="error" />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import { getPortfolio } from '/@/api/portfolio/portfolioApi';
import type { PortfolioView } from '/@/types/portfolio';

/** 稳定身份详情只展示真实主档及明确缺失的后续事实。 */
const route = useRoute();
const router = useRouter();
const portfolio = ref<PortfolioView | null>(null);
const loading = ref(false);
const error = ref('');
async function load() {
  loading.value = true;
  try {
    portfolio.value = await getPortfolio(String(route.params.id));
  } catch (failure) {
    error.value = failure instanceof Error ? failure.message : '组合详情加载失败';
  } finally {
    loading.value = false;
  }
}

function edit() {
  void router.push({ path: '/portfolio', query: { edit: String(route.params.id) } });
}

onMounted(() => {
  void load();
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

.heading span {
  color: var(--el-text-color-secondary);
}

.empty {
  margin-top: 18px;
}
</style>