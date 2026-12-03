<template>
    <el-button v-if="analysis" link type="primary" @click="open = true">查看证据</el-button>
    <el-dialog v-model="open" title="计算与窗口证据" width="85%" append-to-body>
        <p>结论：{{ truth(analysis?.groupTruth) }}；计算版本：{{ analysis?.calculationVersion || analysis?.evidence?.calculationVersion }}</p>
        <el-table :data="expressions" border>
            <el-table-column prop="id" label="表达式" min-width="160" />
            <el-table-column prop="value" label="结果" min-width="160" /><el-table-column prop="outputUnit" label="单位" />
            <el-table-column prop="status" label="状态" /><el-table-column prop="windowStart" label="窗口起始" /><el-table-column prop="windowEnd" label="窗口结束" />
            <el-table-column label="有效/预期"><template #default="{ row }">{{ row.validCount }}/{{ row.expectedCount }}</template></el-table-column>
        </el-table>
        <el-table v-if="conditions.length" :data="conditions" border>
            <el-table-column prop="id" label="条件" min-width="160" /><el-table-column label="结论"><template #default="{ row }">{{ truth(row.truth) }}</template></el-table-column>
            <el-table-column prop="windowStart" label="观察起始" /><el-table-column prop="windowEnd" label="观察结束" />
            <el-table-column label="命中/有效/预期"><template #default="{ row }">{{ row.matchedCount }}/{{ row.validCount }}/{{ row.expectedCount }}</template></el-table-column>
            <el-table-column label="首个失败/缺失"><template #default="{ row }">{{ row.failurePoint?.periodKey || '—' }} {{ row.failurePoint?.reason || '' }}</template></el-table-column>
        </el-table>
        <template v-if="analysis?.inputSeries">
            <div v-for="(series, id) in analysis.inputSeries" :key="id"><h4>{{ series.metricCode }} 完整输入（含预热）</h4>
                <el-table :data="series.points" max-height="320" border><el-table-column prop="periodKey" label="周期" /><el-table-column prop="value" label="输入值" /><el-table-column prop="sourceTime" label="可见时间" /><el-table-column prop="sourceVersion" label="来源版本" /><el-table-column prop="status" label="状态" /></el-table>
            </div>
            <div v-for="(points, id) in analysis.observationPoints" :key="id"><h4>条件 {{ id }} 逐期判断</h4>
                <el-table :data="points" max-height="320" border><el-table-column prop="periodKey" label="周期" /><el-table-column prop="leftValue.value" label="左值" /><el-table-column prop="rightValue.value" label="右值" /><el-table-column label="结论"><template #default="{ row }">{{ truth(row.truth) }}</template></el-table-column><el-table-column prop="reason" label="缺失/失败原因" /></el-table>
            </div>
        </template>
        <p v-else>本次执行保存摘要证据。需要逐期输入时，请在执行前选择“保存完整窗口序列”。</p>
    </el-dialog>
</template>
<script setup lang="ts">
import { computed, ref } from 'vue';
const props = defineProps<{ analysis?: Record<string, any> }>();
const open = ref(false);
const expressions = computed(() => Object.entries(props.analysis?.expressionValues || {}).map(([id, value]) => ({ id, ...(value as object) })));
const conditions = computed(() => Object.entries(props.analysis?.conditionResults || {}).map(([id, value]) => ({ id, ...(value as object) })));
const truth = (value: string) => ({ TRUE: '满足', FALSE: '不满足', UNKNOWN: '数据不足或不可计算' }[value] || '—');
</script>
