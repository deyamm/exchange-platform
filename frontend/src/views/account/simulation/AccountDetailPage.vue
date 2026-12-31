<template>
  <div class="account-detail-page">
    <el-alert v-if="pageError" type="error" :closable="false" :title="pageError" />
    <el-skeleton v-if="!selected && pageLoading" :rows="8" animated />
    <template v-if="selected">
      <header class="account-header">
        <div class="account-identity">
          <div class="account-mark">
            <el-icon><Wallet /></el-icon>
          </div>
          <div>
            <div class="title-line">
              <h3>{{ selected.name }}</h3>
              <el-tag :type="selected.status === 'ENABLED' ? 'success' : 'danger'" size="small">{{
                selected.status === 'ENABLED' ? '启用' : '停用'
              }}</el-tag
              ><el-tag type="info" size="small">{{
                selected.managementMode === 'STRATEGY' ? '策略管理' : '自定义管理'
              }}</el-tag>
            </div>
            <p>
              {{ selected.code }}<span class="identity-separator">|</span>基准：{{
                selected.benchmark?.targetName || '未设置'
              }}
            </p>
          </div>
        </div>
        <div class="header-actions">
          <el-button @click="router.push('/account')">返回列表</el-button
          ><el-button :disabled="saving" @click="profileVisible = true">账户资料</el-button
          ><el-button
            :loading="sectionState.account.loading"
            :disabled="saving"
            :icon="Refresh"
            @click="refreshSelected()"
            >刷新</el-button
          ><el-button
            v-if="selected.managementMode === 'CUSTOM'"
            type="primary"
            :disabled="saving || selected.status !== 'ENABLED' || !!sectionState.account.error"
            @click="openOrder"
            >模拟委托</el-button
          >
        </div>
      </header>
      <div v-if="activeTab !== 'overview'" class="compact-summary">
        <span
          >当前现金 <strong>{{ money(selected.cash) }}</strong></span
        ><span
          >可用 <strong>{{ money(selected.available) }}</strong></span
        ><span
          >冻结 <strong>{{ money(selected.frozen) }}</strong></span
        ><small>账务时间 {{ selected.businessTime || '未知' }}</small>
      </div>
      <el-alert
        v-if="sectionState.account.error"
        :title="sectionState.account.error + '；当前显示上次读取信息，请刷新后操作'"
        type="error"
        :closable="false"
      />
      <el-alert
        v-if="selected.securitiesDiagnostic"
        type="warning"
        :closable="false"
        :title="`证券同步待重试：${selected.securitiesDiagnostic}`"
      />
      <el-alert
        v-if="reconciliation && !reconciliation.consistent"
        type="error"
        :closable="false"
        title="资金流水与余额未能核对，请在资金管理查看账户事实"
      />
      <el-alert
        v-if="sectionState.reconciliation.error"
        type="warning"
        :closable="false"
        :title="`资金对账读取失败：${sectionState.reconciliation.error}`"
      />
      <el-tabs v-model="activeTab" class="account-workspaces" @tab-change="activateWorkspace">
        <el-tab-pane label="账户概览" name="overview">
          <AccountOverview
            :key="selected.id"
            :account="selected"
            :reconciliation="reconciliation"
            :reconciliation-error="sectionState.reconciliation.error"
            :refresh-token="overviewRevision"
            @navigate="navigateWorkspace"
          />
        </el-tab-pane>
        <el-tab-pane label="持仓与交易" name="trading" lazy>
          <div class="workarea-title">
            <div>
              <h3>持仓与交易</h3>
              <p>持仓反映实际证券资产，委托记录保留待处理及历史处理结果。</p>
            </div>
            <el-button
              v-if="selected.managementMode === 'CUSTOM'"
              type="primary"
              :disabled="saving || selected.status !== 'ENABLED' || !!sectionState.account.error"
              @click="openOrder"
              >模拟委托</el-button
            >
          </div>
          <el-tabs v-model="tradingTab" class="secondary-tabs" @tab-change="activateTrading">
            <el-tab-pane label="当前持仓" name="positions"
              ><el-alert
                v-if="sectionState.positions.error"
                :title="sectionState.positions.error"
                type="error"
                :closable="false"
              />
              <div class="table-toolbar">
                <span>数量与成本按当前账务，估值按各行价格日期展示</span
                ><el-button link type="primary" @click="loadPositions">刷新持仓</el-button>
              </div>
              <el-table
                :data="positionRows"
                v-loading="sectionState.positions.loading"
                empty-text="暂无证券持仓"
                row-key="assetCode"
                size="small"
                class="records-table"
              >
                <el-table-column label="证券" min-width="170"
                  ><template #default="{ row }"
                    ><strong>{{ row.assetName }}</strong>
                    <div class="secondary">{{ row.assetCode }}</div></template
                  ></el-table-column
                >
                <el-table-column prop="quantity" label="持仓数量" width="150"
                  ><template #default="{ row }">{{
                    formatQuantity(row.quantity)
                  }}</template></el-table-column
                >
                <el-table-column prop="availableQuantity" label="可卖数量" width="150"
                  ><template #default="{ row }">{{
                    formatQuantity(row.availableQuantity)
                  }}</template></el-table-column
                >
                <el-table-column prop="averageCost" label="移动成本" width="120"
                  ><template #default="{ row }">{{
                    formatPrice(row.averageCost)
                  }}</template></el-table-column
                >
                <el-table-column prop="marketValue" label="市值" width="120"
                  ><template #default="{ row }">{{
                    formatMoney(row.marketValue)
                  }}</template></el-table-column
                >
                <el-table-column prop="unrealizedPnl" label="浮动盈亏" width="120"
                  ><template #default="{ row }"
                    ><span :class="pnlClass(row.unrealizedPnl)">{{
                      formatMoney(row.unrealizedPnl)
                    }}</span></template
                  ></el-table-column
                >
                <el-table-column prop="valuationDate" label="价格日期" width="120" />
                <el-table-column label="估值状态" min-width="180"
                  ><template #default="{ row }"
                    ><el-tag
                      :type="row.valuationStatus === 'MISSING_PRICE' ? 'warning' : 'info'"
                      size="small"
                      >{{ positionStatus(row.valuationStatus) }}</el-tag
                    ></template
                  ></el-table-column
                >
              </el-table>
              <div class="pager">
                <el-pagination
                  v-model:current-page="positionPage"
                  :page-size="20"
                  :total="positionTotal"
                  layout="total, prev, pager, next"
                  @current-change="loadPositions"
                />
              </div>
            </el-tab-pane>
            <el-tab-pane label="委托记录" name="orders"
              ><el-alert
                v-if="sectionState.orders.error"
                :title="sectionState.orders.error"
                type="error"
                :closable="false"
              />
              <div class="table-toolbar">
                <span>提交委托后需等待生效处理；待处理不代表已成交</span
                ><el-button link type="primary" @click="loadOrders">刷新委托</el-button>
              </div>
              <el-table
                :data="orderRows"
                v-loading="sectionState.orders.loading"
                empty-text="暂无委托记录"
                row-key="id"
                size="small"
              >
                <el-table-column prop="effectiveDate" label="生效日" width="110" />
                <el-table-column prop="assetCode" label="股票" width="120" />
                <el-table-column label="方向 / 数量" width="130"
                  ><template #default="s"
                    >{{ s.row.side === 'BUY' ? '买入' : '卖出' }}
                    {{ formatQuantity(s.row.quantity) }}</template
                  ></el-table-column
                >
                <el-table-column prop="referencePrice" label="参考价" width="110"
                  ><template #default="{ row }">{{
                    formatPrice(row.referencePrice)
                  }}</template></el-table-column
                >
                <el-table-column label="状态" width="100"
                  ><template #default="s"
                    ><el-tag :type="orderTag(s.row.status)" size="small">{{
                      orderStatus(s.row.status)
                    }}</el-tag></template
                  ></el-table-column
                >
                <el-table-column prop="diagnostic" label="说明" min-width="160" />
                <el-table-column label="操作" width="90"
                  ><template #default="s"
                    ><el-button
                      v-if="s.row.status === 'PENDING' && selected.managementMode === 'CUSTOM'"
                      link
                      type="danger"
                      :disabled="saving"
                      @click="cancelOrder(s.row.eventId)"
                      >取消</el-button
                    ></template
                  ></el-table-column
                >
              </el-table>
              <div class="pager">
                <el-pagination
                  v-model:current-page="orderPage"
                  :page-size="20"
                  :total="orderTotal"
                  layout="total, prev, pager, next"
                  @current-change="loadOrders"
                />
              </div>
            </el-tab-pane>
          </el-tabs>
        </el-tab-pane>
        <el-tab-pane label="资金管理" name="funds" lazy>
          <div class="workarea-title">
            <div>
              <h3>资金管理</h3>
              <p>虚拟出入金独立记账，不计作投资收益。</p>
            </div>
            <div class="actions">
              <el-button
                type="primary"
                :disabled="saving || selected.status !== 'ENABLED' || !!sectionState.account.error"
                @click="cashDialog('DEPOSIT')"
                >入金</el-button
              ><el-button
                :disabled="saving || selected.status !== 'ENABLED' || !!sectionState.account.error"
                @click="cashDialog('WITHDRAW')"
                >出金</el-button
              >
            </div>
          </div>
          <div class="fund-metrics">
            <article>
              <span>现金余额</span><strong>{{ money(selected.cash) }}</strong
              ><small>包含已冻结部分</small>
            </article>
            <article>
              <span>可用资金</span><strong>{{ money(selected.available) }}</strong
              ><small>当前可用于委托或出金</small>
            </article>
            <article>
              <span>冻结资金</span><strong>{{ money(selected.frozen) }}</strong
              ><small>委托占用，尚未实际支出</small>
            </article>
          </div>
          <div class="reconciliation-bar">
            <div>
              <el-tag
                :type="
                  sectionState.reconciliation.error
                    ? 'danger'
                    : reconciliation
                    ? reconciliation.consistent
                      ? 'success'
                      : 'danger'
                    : 'info'
                "
                >{{
                  sectionState.reconciliation.error
                    ? '核对失败'
                    : reconciliation
                    ? reconciliation.consistent
                      ? '资金核对一致'
                      : '资金存在差异'
                    : '尚未完成核对'
                }}</el-tag
              ><span>余额、流水与活动预留共同核对</span>
            </div>
            <el-button link type="primary" @click="loadReconciliation">重新核对</el-button>
          </div>
          <el-collapse v-if="reconciliation" class="reconciliation-details"
            ><el-collapse-item title="查看核对明细" name="check"
              ><el-descriptions :column="3" border
                ><el-descriptions-item label="账户现金">{{
                  money(reconciliation.cash)
                }}</el-descriptions-item
                ><el-descriptions-item label="流水现金">{{
                  money(reconciliation.ledgerCash)
                }}</el-descriptions-item
                ><el-descriptions-item label="账户冻结">{{
                  money(reconciliation.frozen)
                }}</el-descriptions-item
                ><el-descriptions-item label="流水冻结">{{
                  money(reconciliation.ledgerFrozen)
                }}</el-descriptions-item
                ><el-descriptions-item label="活动预留">{{
                  money(reconciliation.reserved)
                }}</el-descriptions-item></el-descriptions
              ></el-collapse-item
            ></el-collapse
          >
          <div class="section-heading">
            <h4>资金流水</h4>
            <el-button link type="primary" @click="loadLedger">刷新流水</el-button>
          </div>
          <el-alert
            v-if="sectionState.ledger.error"
            :title="sectionState.ledger.error"
            type="error"
            :closable="false"
          />
          <el-table
            v-loading="ledgerLoading"
            class="records-table"
            :data="ledgerRows"
            empty-text="当前查询无资金流水"
            row-key="id"
            ><el-table-column
              prop="businessTime"
              label="业务时间"
              min-width="205"
            /><el-table-column label="类型" width="130"
              ><template #default="scope">{{
                eventLabel(scope.row.eventType)
              }}</template></el-table-column
            ><el-table-column prop="reason" label="说明" min-width="180" /><el-table-column
              label="现金变动"
              width="150"
              ><template #default="scope">{{
                signed(scope.row.cashDelta)
              }}</template></el-table-column
            ><el-table-column label="变动后余额" width="150"
              ><template #default="scope">{{
                money(scope.row.cashAfter)
              }}</template></el-table-column
            ></el-table
          >
          <div class="pager">
            <el-pagination
              v-model:current-page="ledgerPage"
              :page-size="20"
              :total="ledgerTotal"
              layout="total, prev, pager, next"
              @current-change="loadLedger"
            />
          </div>
        </el-tab-pane>
        <el-tab-pane label="收益分析" name="returns" lazy
          ><AccountReturns
            :key="selected.id"
            :account-id="selected.id"
            :refresh-token="returnsRevision"
            @changed="refreshSelected('returns')"
        /></el-tab-pane>
        <el-tab-pane label="日终与核算" name="accounting" lazy>
          <div class="workarea-title">
            <div>
              <h3>日终与核算</h3>
              <p>查询已保存资产事实、历史修订和公司行动依据。</p>
            </div>
          </div>
          <el-tabs v-model="accountingTab" class="secondary-tabs" @tab-change="activateAccounting">
            <el-tab-pane label="日终快照" name="snapshots"
              ><AccountSnapshots
                :key="selected.id"
                :account-id="selected.id"
                :refresh-token="snapshotsRevision"
                @changed="refreshSelected('snapshots')"
            /></el-tab-pane>
            <el-tab-pane label="公司行动" name="actions"
              ><el-alert
                v-if="sectionState.actions.error"
                :title="sectionState.actions.error"
                type="error"
                :closable="false"
              />
              <div class="table-toolbar">
                <span>原事件与核算记录按证券、权益日追溯</span
                ><el-button link type="primary" @click="loadActions">刷新记录</el-button>
              </div>
              <el-table
                :data="actionRows"
                v-loading="sectionState.actions.loading"
                empty-text="暂无公司行动记录"
                row-key="id"
                size="small"
                class="records-table"
              >
                <el-table-column prop="exDate" label="权益日" width="120" />
                <el-table-column prop="assetCode" label="股票" width="120" />
                <el-table-column prop="sourceKey" label="来源事件" min-width="250" />
                <el-table-column prop="appliedAt" label="入账时间" min-width="200" />
                <el-table-column label="核算记录" width="110"
                  ><template #default="s"
                    ><el-button
                      link
                      type="primary"
                      @click="
                        actionDetail = s.row;
                        actionVisible = true;
                      "
                      >查看</el-button
                    ></template
                  ></el-table-column
                >
              </el-table>
              <div class="pager">
                <el-pagination
                  v-model:current-page="actionPage"
                  :page-size="20"
                  :total="actionTotal"
                  layout="total, prev, pager, next"
                  @current-change="loadActions"
                />
              </div>
            </el-tab-pane>
          </el-tabs>
        </el-tab-pane>
        <el-tab-pane
          v-if="selected.managementMode === 'STRATEGY'"
          label="策略运行"
          name="strategy"
          lazy
          ><AccountStrategyRuntime
            :key="selected.id"
            :account="selected"
            :refresh-token="strategyRevision"
            @changed="refreshSelected('strategy')"
        /></el-tab-pane>
      </el-tabs>
      <el-drawer v-model="profileVisible" title="账户资料" size="min(640px, 96vw)">
        <el-descriptions :column="1" border
          ><el-descriptions-item label="账户编码">{{ selected.code }}</el-descriptions-item
          ><el-descriptions-item label="名称">{{ selected.name }}</el-descriptions-item
          ><el-descriptions-item label="说明">{{
            selected.description || '未填写'
          }}</el-descriptions-item
          ><el-descriptions-item label="初始资金">{{
            money(selected.initialCash)
          }}</el-descriptions-item
          ><el-descriptions-item label="基准">{{
            selected.benchmark
              ? `${selected.benchmark.targetName} · ${selected.benchmark.targetCode}`
              : '未设置'
          }}</el-descriptions-item
          ><el-descriptions-item label="资金份额">{{
            formatQuantity(selected.shares)
          }}</el-descriptions-item
          ><el-descriptions-item label="净值段">{{
            selected.segment || '未建立'
          }}</el-descriptions-item
          ><el-descriptions-item label="估值状态">{{
            valuationLabel(selected.valuationKind)
          }}</el-descriptions-item
          ><el-descriptions-item label="账务时间">{{
            selected.businessTime || '未知'
          }}</el-descriptions-item></el-descriptions
        >
        <div class="drawer-actions">
          <el-button type="primary" :disabled="saving" @click="openEdit">编辑资料</el-button
          ><el-button
            v-if="selected.managementMode === 'CUSTOM'"
            @click="strategySetupVisible = true"
            >策略管理设置与历史</el-button
          >
        </div>
      </el-drawer>
      <el-drawer
        v-if="selected.managementMode === 'CUSTOM'"
        v-model="strategySetupVisible"
        title="策略管理设置与历史"
        size="min(1100px, 96vw)"
        ><AccountStrategyRuntime
          v-if="strategySetupVisible"
          :key="selected.id"
          :account="selected"
          :refresh-token="strategyRevision"
          @changed="refreshSelected('strategy')"
      /></el-drawer>
      <el-drawer v-model="actionVisible" title="公司行动核算详情" size="min(1000px, 96vw)"
        ><template v-if="actionDetail"
          ><el-descriptions :column="2" border
            ><el-descriptions-item label="证券">{{ actionDetail.assetCode }}</el-descriptions-item
            ><el-descriptions-item label="权益日">{{ actionDetail.exDate }}</el-descriptions-item
            ><el-descriptions-item label="来源事件">{{
              actionDetail.sourceKey
            }}</el-descriptions-item
            ><el-descriptions-item label="入账时间">{{
              actionDetail.appliedAt
            }}</el-descriptions-item></el-descriptions
          >
          <h4 class="evidence-title">核算记录</h4>
          <pre class="action-evidence">{{ actionDetail.resultJson }}</pre>
          <details>
            <summary>查看来源依据</summary>
            <pre class="action-evidence">{{ actionDetail.sourceJson }}</pre>
          </details></template
        ></el-drawer
      >
    </template>
    <el-dialog
      v-model="createVisible"
      :title="editing ? '编辑账户资料' : '新建模拟账户'"
      :close-on-click-modal="false"
      :show-close="!saving"
      :close-on-press-escape="!saving"
      width="500px"
      destroy-on-close
      ><el-form label-width="92px"
        ><el-form-item label="账户编码"
          ><el-input v-model="createForm.code" :disabled="!!editing" maxlength="64" /></el-form-item
        ><el-form-item label="账户名称"
          ><el-input v-model="createForm.name" maxlength="100" /></el-form-item
        ><el-form-item label="说明"
          ><el-input
            v-model="createForm.description"
            type="textarea"
            maxlength="1000" /></el-form-item
        ><el-form-item label="初始资金"
          ><el-input
            v-model="createForm.initialCash"
            :disabled="!!editing"
            inputmode="decimal"
            placeholder="例如 10000.00" /></el-form-item
        ><el-form-item label="指数基准"
          ><el-input
            v-model="createForm.benchmarkCode"
            placeholder="可选，例如 000300.SH" /></el-form-item></el-form
      ><template #footer
        ><el-button :disabled="saving" @click="createVisible = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="create">{{
          editing ? '保存' : '创建'
        }}</el-button></template
      ></el-dialog
    >
    <el-dialog
      v-model="cashVisible"
      :close-on-click-modal="false"
      :show-close="!saving"
      :close-on-press-escape="!saving"
      :title="
        (cashDirection === 'DEPOSIT' ? '虚拟入金 · ' : '虚拟出金 · ') + (cashAccount?.name || '')
      "
      width="460px"
      destroy-on-close
      ><el-form label-width="80px"
        ><el-form-item label="金额"
          ><el-input v-model="cashForm.amount" inputmode="decimal" /></el-form-item
        ><el-form-item label="原因"
          ><el-input v-model="cashForm.reason" maxlength="500" /></el-form-item></el-form
      ><template #footer
        ><el-button :disabled="saving" @click="cashVisible = false">取消</el-button
        ><el-button type="primary" :loading="saving" @click="submitCash">提交</el-button></template
      ></el-dialog
    >
    <el-dialog
      v-model="orderVisible"
      title="日级模拟委托"
      width="480px"
      :close-on-click-modal="false"
      :show-close="!saving"
      :close-on-press-escape="!saving"
    >
      <el-form label-width="90px">
        <el-form-item label="股票代码"
          ><el-input v-model="orderForm.assetCode" :disabled="saving" placeholder="例如 600000.SH"
        /></el-form-item>
        <el-form-item label="方向"
          ><el-select v-model="orderForm.side" :disabled="saving"
            ><el-option label="买入" value="BUY" /><el-option
              label="卖出"
              value="SELL" /></el-select
        ></el-form-item>
        <el-form-item label="数量（股）"
          ><el-input
            v-model="orderForm.quantity"
            :disabled="saving"
            :inputmode="orderForm.side === 'BUY' ? 'numeric' : 'decimal'"
        /></el-form-item>
      </el-form>
      <el-descriptions v-if="orderPreview" :column="1" border>
        <el-descriptions-item label="股票"
          >{{ orderPreview.assetName }} · {{ orderPreview.assetCode }}</el-descriptions-item
        >
        <el-descriptions-item label="生效日 / 参考价"
          >{{ orderPreview.effectiveDate }} /
          {{ formatPrice(orderPreview.referencePrice) }}</el-descriptions-item
        >
        <el-descriptions-item label="费用 / 需占资金"
          >{{ formatMoney(orderPreview.fee) }} /
          {{ formatMoney(orderPreview.requiredCash) }}</el-descriptions-item
        >
      </el-descriptions>
      <template #footer>
        <el-button :disabled="saving" @click="closeOrder">关闭</el-button>
        <el-button :loading="saving" @click="previewOrder">预览</el-button>
        <el-button type="primary" :loading="saving" :disabled="!orderPreview" @click="submitOrder"
          >提交委托</el-button
        >
      </template>
    </el-dialog>
  </div>
</template>
<script setup lang="ts">
import { formatMoney, formatPrice, formatQuantity } from '/@/utils/investmentDisplay';
import { onBeforeUnmount, reactive, ref, watch } from 'vue';
import { Refresh, Wallet } from '@element-plus/icons-vue';
import AccountOverview from './AccountOverview.vue';
import { pnlClass } from '/@/utils/accountPresentation';
import { useRoute, useRouter } from 'vue-router';
import AccountStrategyRuntime from './AccountStrategyRuntime.vue';
import AccountSnapshots from './AccountSnapshots.vue';
import AccountReturns from './AccountReturns.vue';
import { ElMessage } from 'element-plus';
import {
  getAccount,
  getAccountLedger,
  postAccountCashFlow,
  reconcileAccount,
  updateAccount,
  previewAccountOrder,
  submitAccountOrder,
  cancelAccountOrder,
  getAccountOrders,
  getAccountPositions,
  getAccountCorporateActions,
} from '/@/api/account/accountApi';
import type {
  AccountLedgerView,
  AccountReconciliationView,
  AccountView,
  AccountOrderPreviewView,
  AccountOrderView,
  AccountPositionView,
  AccountCorporateActionView,
} from '/@/types/account';
const route = useRoute();
const router = useRouter();
let routeSerial = 0;
const selected = ref<AccountView | null>(null);
const ledgerRows = ref<AccountLedgerView[]>([]);
const reconciliation = ref<AccountReconciliationView | null>(null);
const orderRows = ref<AccountOrderView[]>([]);
const positionRows = ref<AccountPositionView[]>([]);
const actionRows = ref<AccountCorporateActionView[]>([]);
const orderVisible = ref(false);
const orderPreview = ref<AccountOrderPreviewView | null>(null);
const orderForm = reactive({ assetCode: '', side: 'BUY' as 'BUY' | 'SELL', quantity: '' });
const orderAccount = ref<AccountView | null>(null);
let orderInputEpoch = 0;
watch(
  () => [orderForm.assetCode, orderForm.side, orderForm.quantity],
  () => {
    orderPreview.value = null;
    orderInputEpoch++;
  },
);
const activeTab = ref('overview');
const tradingTab = ref('positions');
const accountingTab = ref('snapshots');
const profileVisible = ref(false);
const strategySetupVisible = ref(false);
const actionVisible = ref(false);
const actionDetail = ref<AccountCorporateActionView | null>(null);
const pageLoading = ref(false);
const overviewRevision = ref(0);
const returnsRevision = ref(0);
const snapshotsRevision = ref(0);
const strategyRevision = ref(0);
type Section = 'account' | 'ledger' | 'orders' | 'positions' | 'actions' | 'reconciliation';
const sectionState = reactive(
  Object.fromEntries(
    ['account', 'ledger', 'orders', 'positions', 'actions', 'reconciliation'].map((key) => [
      key,
      { loading: false, error: '', loaded: false, serial: 0 },
    ]),
  ) as Record<Section, { loading: boolean; error: string; loaded: boolean; serial: number }>,
);
const ledgerLoading = ref(false);
const saving = ref(false);
const pageError = ref('');
const createVisible = ref(false);
const cashVisible = ref(false);
const cashDirection = ref<'DEPOSIT' | 'WITHDRAW'>('DEPOSIT');
const createForm = reactive({
  code: '',
  name: '',
  description: '',
  initialCash: '0.00',
  benchmarkCode: '',
});
const cashForm = reactive({ amount: '', reason: '' });
let selectionEpoch = 0;
const orderPage = ref(1);
const orderTotal = ref(0);
const positionPage = ref(1);
const positionTotal = ref(0);
const actionPage = ref(1);
const actionTotal = ref(0);
const editing = ref<AccountView | null>(null);
const cashAccount = ref<AccountView | null>(null);
const ledgerPage = ref(1);
const ledgerTotal = ref(0);
/** 每个区域独立处理失败和迟到响应，不因行情读取失败吞掉资金刷新。 */
async function readSection<T>(
  kind: Section,
  request: (id: string) => Promise<T>,
  commit: (value: T) => void,
) {
  if (!selected.value) return;
  const id = selected.value.id;
  const epoch = selectionEpoch;
  const state = sectionState[kind];
  const serial = ++state.serial;
  state.loading = true;
  state.error = '';
  if (kind === 'ledger') ledgerLoading.value = true;
  try {
    const value = await request(id);
    if (epoch !== selectionEpoch || serial !== state.serial || selected.value?.id !== id) return;
    commit(value);
    state.loaded = true;
  } catch (e) {
    if (epoch === selectionEpoch && serial === state.serial) state.error = message(e);
  } finally {
    if (epoch === selectionEpoch && serial === state.serial) {
      state.loading = false;
      if (kind === 'ledger') ledgerLoading.value = false;
    }
  }
}
const loadLedger = () =>
  readSection(
    'ledger',
    (id) => getAccountLedger(id, ledgerPage.value),
    (value) => {
      ledgerRows.value = value.records;
      ledgerTotal.value = value.total;
    },
  );
const loadOrders = () =>
  readSection(
    'orders',
    (id) => getAccountOrders(id, orderPage.value),
    (value) => {
      orderRows.value = value.records;
      orderTotal.value = value.total;
    },
  );
const loadPositions = () =>
  readSection(
    'positions',
    (id) => getAccountPositions(id, positionPage.value),
    (value) => {
      positionRows.value = value.records;
      positionTotal.value = value.total;
    },
  );
const loadActions = () =>
  readSection(
    'actions',
    (id) => getAccountCorporateActions(id, actionPage.value),
    (value) => {
      actionRows.value = value.records;
      actionTotal.value = value.total;
    },
  );
const loadReconciliation = () =>
  readSection('reconciliation', reconcileAccount, (value) => {
    reconciliation.value = value;
  });
function navigateWorkspace(tab: string) {
  activeTab.value = tab;
  void activateWorkspace(tab);
}
async function activateWorkspace(tab: string | number) {
  if (tab === 'funds')
    await Promise.all([
      !(sectionState.ledger.loaded || sectionState.ledger.loading) && loadLedger(),
      !sectionState.reconciliation.loaded && loadReconciliation(),
    ]);
  if (tab === 'trading') await activateTrading(tradingTab.value);
  if (tab === 'accounting') await activateAccounting(accountingTab.value);
}
async function activateTrading(tab: string | number) {
  if (tab === 'positions' && !sectionState.positions.loaded) await loadPositions();
  if (tab === 'orders' && !sectionState.orders.loaded) await loadOrders();
}
async function activateAccounting(tab: string | number) {
  if (tab === 'actions' && !sectionState.actions.loaded) await loadActions();
}
/** 刷新保留当前查询/分页/记录，仅账户身份变化才重置。 */
async function refreshSelected(origin = '') {
  if (!selected.value) return;
  const id = selected.value.id;
  const epoch = selectionEpoch;
  await readSection('account', getAccount, (account) => {
    selected.value = account;
  });
  if (epoch !== selectionEpoch || selected.value?.id !== id) return;
  overviewRevision.value++;
  if (origin !== 'returns') returnsRevision.value++;
  if (origin !== 'snapshots') snapshotsRevision.value++;
  if (origin !== 'strategy') strategyRevision.value++;
  if (selected.value.managementMode === 'STRATEGY' && strategySetupVisible.value) {
    strategySetupVisible.value = false;
    profileVisible.value = false;
    activeTab.value = 'strategy';
  }
  if (selected.value.managementMode === 'CUSTOM' && activeTab.value === 'strategy')
    activeTab.value = 'overview';
  await Promise.all([
    loadReconciliation(),
    (sectionState.ledger.loaded || sectionState.ledger.loading) && loadLedger(),
    (sectionState.orders.loaded || sectionState.orders.loading) && loadOrders(),
    (sectionState.positions.loaded || sectionState.positions.loading) && loadPositions(),
    (sectionState.actions.loaded || sectionState.actions.loading) && loadActions(),
  ]);
}
async function selectAccount(row: AccountView) {
  selected.value = row;
  await loadReconciliation();
}
function orderTag(status: string): 'warning' | 'success' | 'danger' | 'info' {
  return (
    (
      { PENDING: 'warning', FILLED: 'success', REJECTED: 'danger', CANCELLED: 'info' } as Record<
        string,
        'warning' | 'success' | 'danger' | 'info'
      >
    )[status] || 'info'
  );
}
function positionStatus(status: string) {
  return (
    (
      {
        VALUED: '有效估值',
        MISSING_PRICE: '缺少价格',
        SUSPENDED_USING_LAST_CLOSE: '停牌 · 使用有效旧价',
      } as Record<string, string>
    )[status] || status
  );
}
/** 保存账户基础资料后回读详情。 */
async function create() {
  if (
    !createForm.code.trim() ||
    !createForm.name.trim() ||
    !/^\d+(?:\.\d{1,2})?$/.test(createForm.initialCash)
  ) {
    ElMessage.warning('请填写账户编码、名称及有效金额');
    return;
  }
  if (saving.value) return;
  const epoch = selectionEpoch;
  saving.value = true;
  const request = {
    code: createForm.code.trim(),
    name: createForm.name.trim(),
    description: createForm.description.trim() || undefined,
    initialCash: canonicalMoney(createForm.initialCash),
    benchmarkCode: createForm.benchmarkCode.trim() || undefined,
  };
  try {
    if (!editing.value) return;
    const account = await updateAccount(editing.value.id, {
      version: editing.value.version,
      name: request.name,
      description: request.description,
      benchmarkCode: request.benchmarkCode,
    });
    if (epoch !== selectionEpoch) return;
    createVisible.value = false;
    if (selected.value?.id === account.id) {
      selected.value = account;
      await refreshSelected();
    }
    if (epoch === selectionEpoch) ElMessage.success('账户资料已保存');
  } catch (failure) {
    if (epoch === selectionEpoch) ElMessage.error(message(failure));
  } finally {
    if (epoch === selectionEpoch) saving.value = false;
  }
}
/** 打开虚拟入金或出金输入。 */
function cashDialog(direction: 'DEPOSIT' | 'WITHDRAW') {
  if (
    saving.value ||
    !selected.value ||
    selected.value.status !== 'ENABLED' ||
    sectionState.account.error
  )
    return;
  cashAccount.value = selected.value;
  cashDirection.value = direction;
  Object.assign(cashForm, { amount: '', reason: '' });
  cashVisible.value = true;
}
/** 提交一个带新业务事件身份的资金事实并回读数据库原流水。 */
async function submitCash() {
  if (saving.value) return;
  if (
    !cashAccount.value ||
    !/^\d+(?:\.\d{1,2})?$/.test(cashForm.amount) ||
    canonicalMoney(cashForm.amount) === '0.00' ||
    !cashForm.reason.trim()
  ) {
    ElMessage.warning('请输入正金额及资金变动原因');
    return;
  }
  const epoch = selectionEpoch;
  saving.value = true;
  const id = cashAccount.value.id;
  const request = {
    direction: cashDirection.value,
    amount: canonicalMoney(cashForm.amount),
    reason: cashForm.reason.trim(),
  };
  try {
    await postAccountCashFlow(id, {
      ...request,
      eventId: pendingEvent('cash', { id, ...request }),
    });
    completeEvent('cash', { id, ...request });
    if (epoch !== selectionEpoch) return;
    cashVisible.value = false;
    if (selected.value?.id === id) await refreshSelected();
    if (epoch === selectionEpoch)
      ElMessage.success(request.direction === 'DEPOSIT' ? '入金已记账' : '出金已记账');
  } catch (failure) {
    if (epoch === selectionEpoch) ElMessage.error(message(failure));
  } finally {
    if (epoch === selectionEpoch) saving.value = false;
  }
}
/** 初始化日级委托输入与预览。 */
function openOrder() {
  if (
    !selected.value ||
    saving.value ||
    selected.value.status !== 'ENABLED' ||
    selected.value.managementMode !== 'CUSTOM' ||
    sectionState.account.error
  )
    return;
  orderInputEpoch++;
  Object.assign(orderForm, { assetCode: '', side: 'BUY', quantity: '' });
  orderAccount.value = selected.value;
  orderPreview.value = null;
  orderVisible.value = true;
}
/** 同一账户/输入的预览和提交使用相同委托身份。 */
function orderRequest(account: AccountView, previewFingerprint?: string) {
  const payload = {
    account: account.id,
    code: orderForm.assetCode.trim().toUpperCase(),
    side: orderForm.side,
    quantity: orderForm.quantity.trim(),
  };
  return {
    eventId: pendingEvent('order', payload),
    assetCode: payload.code,
    side: payload.side,
    quantity: payload.quantity,
    version: account.version,
    previewFingerprint: previewFingerprint ? previewFingerprint : '',
  };
}
async function previewOrder() {
  if (saving.value) return;
  const account = orderAccount.value;
  const validQuantity =
    orderForm.side === 'BUY'
      ? /^[1-9][0-9]{0,11}$/.test(orderForm.quantity)
      : /^(?:0|[1-9][0-9]{0,11})(?:\.[0-9]{1,18})?$/.test(orderForm.quantity) &&
        /[1-9]/.test(orderForm.quantity);
  if (
    !account ||
    !/^[0-9]{6}\.(SH|SZ)$/.test(orderForm.assetCode.trim().toUpperCase()) ||
    !validQuantity
  ) {
    ElMessage.warning('请输入有效股票代码和数量');
    return;
  }
  saving.value = true;
  const request = orderRequest(account);
  const epoch = orderInputEpoch;
  try {
    const preview = await previewAccountOrder(account.id, request);
    if (epoch === orderInputEpoch && orderVisible.value && orderAccount.value?.id === account.id)
      orderPreview.value = preview;
  } catch (failure) {
    if (epoch === orderInputEpoch) ElMessage.error(message(failure));
  } finally {
    if (epoch === orderInputEpoch) saving.value = false;
  }
}
async function submitOrder() {
  const account = orderAccount.value;
  const preview = orderPreview.value;
  if (
    !account ||
    !preview ||
    saving.value ||
    preview.assetCode !== orderForm.assetCode.trim().toUpperCase() ||
    preview.side !== orderForm.side ||
    preview.quantity !== orderForm.quantity.trim()
  )
    return;
  const epoch = selectionEpoch;
  saving.value = true;
  const request = orderRequest(account, preview.fingerprint);
  const eventPayload = {
    account: account.id,
    code: request.assetCode,
    side: request.side,
    quantity: request.quantity,
  };
  try {
    await submitAccountOrder(account.id, request);
    completeEvent('order', eventPayload);
    if (epoch !== selectionEpoch) return;
    orderVisible.value = false;
    if (selected.value?.id === account.id) await refreshSelected();
    if (epoch === selectionEpoch) ElMessage.success('委托已提交');
  } catch (failure) {
    if (epoch === selectionEpoch) ElMessage.error(message(failure));
  } finally {
    if (epoch === selectionEpoch) saving.value = false;
  }
}
async function cancelOrder(event: string) {
  if (!selected.value || saving.value) return;
  const accountId = selected.value.id;
  const epoch = selectionEpoch;
  saving.value = true;
  try {
    await cancelAccountOrder(accountId, event);
    if (epoch !== selectionEpoch) return;
    if (selected.value?.id === accountId) await refreshSelected();
    if (epoch === selectionEpoch) ElMessage.success('委托已取消');
  } catch (failure) {
    if (epoch === selectionEpoch) ElMessage.error(message(failure));
  } finally {
    if (epoch === selectionEpoch) saving.value = false;
  }
}
function orderStatus(status: string) {
  return (
    (
      { PENDING: '待处理', FILLED: '已成交', REJECTED: '已拒绝', CANCELLED: '已取消' } as Record<
        string,
        string
      >
    )[status] || status
  );
}
function valuationLabel(kind: string) {
  return (
    (
      {
        CASH_ONLY: '纯现金估值',
        SECURITIES: '现金与持仓估值',
        PENDING_SECURITIES: '估值待确认',
      } as Record<string, string>
    )[kind] || '估值不可用'
  );
}
function closeOrder() {
  if (saving.value) return;
  orderInputEpoch++;
  orderVisible.value = false;
}
/** 同义金额文本使用同一未决事件身份，避免模糊响应后改写小数位重复入账。 */
function canonicalMoney(value: string) {
  const [whole, fraction = ''] = value.split('.');
  return `${whole.replace(/^0+(?=\d)/, '')}.${fraction.padEnd(2, '0')}`;
}
/** 按金额展示精度格式化人民币。 */ function money(value: string) {
  return `${formatMoney(value)} 元`;
}
/** 保留服务端现金流水正负号。 */ function signed(value: string) {
  return `${value.startsWith('-') ? '' : '+'}${formatMoney(value)} 元`;
}
/** 为每次新操作产生独立业务身份。 */ function eventId() {
  return `WEB-${Date.now()}-${crypto.randomUUID()}`;
}
/** 将统一错误对象转换为页面提示。 */ function message(failure: unknown) {
  if (typeof failure === 'object' && failure && 'message' in failure)
    return String(failure.message);
  return '操作失败，请刷新后重试';
}
/** 编辑只替换基础资料；编码和初始资金保持创建事实。 */
function openEdit() {
  if (!selected.value || saving.value) return;
  editing.value = selected.value;
  Object.assign(createForm, {
    code: selected.value.code,
    name: selected.value.name,
    description: selected.value.description || '',
    initialCash: selected.value.initialCash,
    benchmarkCode: selected.value.benchmark?.targetCode || '',
  });
  createVisible.value = true;
}
/** 模糊网络结果重试及刷新后保留同内容业务身份，成功才清理。 */
function pendingEvent(kind: string, request: unknown) {
  const key = 'h-pending-' + kind;
  const payload = JSON.stringify(request);
  const pending = readPending(key);
  if (pending[payload]) return pending[payload];
  const id = eventId();
  pending[payload] = id;
  sessionStorage.setItem(key, JSON.stringify(pending));
  return id;
}
/** 成功只移除当前操作身份，保留其他账户或输入的未决资金事件。 */
function completeEvent(kind: string, request: unknown) {
  const key = 'h-pending-' + kind;
  const pending = readPending(key);
  delete pending[JSON.stringify(request)];
  sessionStorage.setItem(key, JSON.stringify(pending));
}
/** 原始未决事件列表只保存本地输入和业务身份，不保存可信余额。 */
function readPending(key: string): Record<string, string> {
  const raw = sessionStorage.getItem(key);
  if (raw) {
    try {
      const parsed: unknown = JSON.parse(raw);
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        return Object.fromEntries(
          Object.entries(parsed).filter((entry) => typeof entry[1] === 'string'),
        );
      }
    } catch {
      // 损坏的本地输入不作为业务事实。
    }
  }
  return {};
}
/** 流水类型用账户业务用语展示。 */
function eventLabel(kind: string) {
  return (
    (
      {
        INITIAL: '初始资金',
        DEPOSIT: '外部入金',
        WITHDRAW: '外部出金',
        RESERVE: '资金冻结',
        RELEASE: '释放冻结',
        SETTLEMENT: '成交扣款',
        SELL_PROCEEDS: '卖出回款',
        DIVIDEND: '现金分红',
      } as Record<string, string>
    )[kind] || kind
  );
}
/** 路由身份变化清理所有列表、详情及操作目标；未决事件身份仍按原账户保存。 */
watch(
  () => route.params.id,
  async (id) => {
    const serial = ++routeSerial;
    selectionEpoch++;
    orderInputEpoch++;
    selected.value = null;
    activeTab.value = 'overview';
    tradingTab.value = 'positions';
    accountingTab.value = 'snapshots';
    ledgerRows.value = [];
    orderRows.value = [];
    positionRows.value = [];
    actionRows.value = [];
    reconciliation.value = null;
    ledgerPage.value = orderPage.value = positionPage.value = actionPage.value = 1;
    ledgerTotal.value = orderTotal.value = positionTotal.value = actionTotal.value = 0;
    createVisible.value = cashVisible.value = orderVisible.value = false;
    profileVisible.value = strategySetupVisible.value = actionVisible.value = false;
    actionDetail.value = null;
    editing.value = null;
    cashAccount.value = null;
    orderAccount.value = null;
    orderPreview.value = null;
    saving.value = false;
    for (const state of Object.values(sectionState)) {
      state.serial++;
      state.loading = state.loaded = false;
      state.error = '';
    }
    pageError.value = '';
    if (typeof id !== 'string' || !id) {
      pageError.value = '账户标识无效';
      return;
    }
    pageLoading.value = true;
    try {
      const account = await getAccount(id);
      if (serial === routeSerial) await selectAccount(account);
    } catch (failure) {
      if (serial === routeSerial) pageError.value = message(failure);
    } finally {
      if (serial === routeSerial) pageLoading.value = false;
    }
  },
  { immediate: true },
);
onBeforeUnmount(() => {
  routeSerial++;
  selectionEpoch++;
  orderInputEpoch++;
});
</script>
<style scoped>
.account-detail-page {
  display: grid;
  gap: 16px;
  padding: 4px;
  color: var(--el-text-color-primary);
  min-width: 0;
}
.account-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 22px;
  padding: 24px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 14px;
  background: var(--el-bg-color);
}
.account-identity,
.title-line,
.header-actions,
.actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.account-identity {
  flex-wrap: nowrap;
  min-width: 0;
  gap: 16px;
}
.title-line h3 {
  font-size: 23px;
  overflow-wrap: anywhere;
}
.account-mark {
  width: 50px;
  height: 50px;
  border-radius: 14px;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  color: #3874dd;
  background: #edf4ff;
  font-size: 25px;
}
h3,
h4,
p {
  margin: 0;
}
p {
  margin-top: 8px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--el-text-color-secondary);
}
.identity-separator {
  margin: 0 12px;
  color: var(--el-border-color);
}
.header-actions {
  justify-content: flex-end;
}
.header-actions :deep(.el-button),
.actions :deep(.el-button) {
  margin-left: 0;
}
.compact-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 14px 28px;
  padding: 14px 22px;
  border-radius: 10px;
  background: var(--el-fill-color-light);
  font-size: 12px;
  color: var(--el-text-color-regular);
}
.compact-summary strong {
  margin-left: 8px;
  font-variant-numeric: tabular-nums;
}
.compact-summary small {
  color: var(--el-text-color-secondary);
  margin-left: auto;
}
.account-workspaces {
  min-width: 0;
}
.account-workspaces > :deep(.el-tabs__header) {
  background: var(--el-bg-color);
  margin: 0 0 20px;
  padding: 4px 22px 0;
  border-radius: 12px;
}
.account-workspaces > :deep(.el-tabs__header .el-tabs__item) {
  height: 54px;
  font-size: 14px;
}
.account-workspaces > :deep(.el-tabs__content) {
  overflow: visible;
}
.account-workspaces > :deep(.el-tabs__content > .el-tab-pane:not(#pane-overview)) {
  padding: 24px;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
}
.workarea-title,
.section-heading,
.table-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  flex-wrap: wrap;
  margin-bottom: 20px;
}
.workarea-title h3 {
  font-size: 18px;
}
.table-toolbar {
  margin-bottom: 12px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.secondary-tabs {
  min-width: 0;
}
.pager {
  display: flex;
  justify-content: flex-end;
  overflow-x: auto;
  padding-top: 18px;
}
.secondary {
  color: var(--el-text-color-secondary);
  font-size: 12px;
  margin-top: 4px;
}
.fund-metrics {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 16px;
  margin-bottom: 22px;
}
.fund-metrics article {
  display: flex;
  flex-direction: column;
  gap: 12px;
  background: var(--el-fill-color-light);
  padding: 22px;
  border-radius: 12px;
  border-top: 3px solid #dbe6f8;
}
.fund-metrics span {
  font-size: 13px;
  color: var(--el-text-color-regular);
}
.fund-metrics strong {
  font-size: 24px;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}
.fund-metrics small {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.reconciliation-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  padding: 14px 18px;
  background: var(--el-fill-color-light);
  border-radius: 8px;
}
.reconciliation-bar span {
  margin-left: 12px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.reconciliation-details {
  margin: 12px 0 24px;
}
.drawer-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 24px;
}
.evidence-title {
  margin: 24px 0 14px;
}
.action-evidence {
  max-height: 55vh;
  overflow: auto;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  background: var(--el-fill-color-light);
  border-radius: 8px;
  padding: 16px;
  font-size: 12px;
  line-height: 1.7;
}
.gain {
  color: #d44848;
}
.loss {
  color: #21936a;
}
@media (max-width: 1100px) {
  .account-header {
    align-items: flex-start;
    flex-direction: column;
  }
  .header-actions {
    justify-content: flex-start;
  }
}
@media (max-width: 680px) {
  .account-header {
    padding: 18px;
  }
  .account-mark {
    display: none;
  }
  .fund-metrics {
    grid-template-columns: minmax(0, 1fr);
  }
  .account-workspaces > :deep(.el-tabs__content > .el-tab-pane:not(#pane-overview)) {
    padding: 16px;
  }
}
</style>
