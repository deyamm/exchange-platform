<template>
    <el-dialog
        :model-value="open"
        :title="`${tag?.tagName || ''} · 关联规则`"
        width="780px"
        destroy-on-close
        @close="close"
    >
        <el-alert
            title="关联会更新共享规则的标签输出；规则的所有已绑定标的都会重新计算。"
            type="info"
            :closable="false"
        />
        <el-radio-group
            v-model="mode"
            @change="
                pageNo = 1;
                load();
            "
        >
            <el-radio-button label="linked">已关联</el-radio-button>
            <el-radio-button label="choose">选择已有规则</el-radio-button>
        </el-radio-group>
        <el-button @click="emit('create-rule')">新建指标规则</el-button>
        <el-input
            v-if="mode === 'choose'"
            v-model="keyword"
            placeholder="规则名称/编码"
            clearable
            @keyup.enter="
                pageNo = 1;
                load();
            "
        >
            <template #append>
                <el-button
                    @click="
                        pageNo = 1;
                        load();
                    "
                >
                    查询
                </el-button>
            </template>
        </el-input>
        <el-alert v-if="failed" type="error" title="规则加载失败" :closable="false">
            <el-button link @click="load">重试</el-button>
        </el-alert>
        <el-table :data="rows" v-loading="loading" border>
            <el-table-column prop="ruleName" label="规则" />
            <el-table-column label="输出">
                <template #default="{ row }">
                    {{ row.notificationEnabled === false ? '仅标签' : '提醒' }}
                    {{ row.outputTags?.map((t: any) => t.tagName).join('、') }}
                </template>
            </el-table-column>
            <el-table-column label="操作">
                <template #default="{ row }">
                    <el-button v-if="mode === 'choose'" link type="primary" :disabled="pending" @click="link(row)">
                        关联此规则
                    </el-button>
                    <el-button link @click="emit('manage-rule', row.ruleCode)">管理规则</el-button>
                </template>
            </el-table-column>
        </el-table>
        <el-pagination
            v-model:current-page="pageNo"
            :page-size="20"
            :total="total"
            layout="total, prev, pager, next"
            @current-change="load"
        />
    </el-dialog>
</template>
<script setup lang="ts">
/** 复用共享规则管理标签输出，关联时保留完整条件并回传版本校验。 */
import { ref, watch, onBeforeUnmount } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import { queryTagRules } from '/@/api/tag/tagApi';
import { getAlertRule, queryAlertRulePage, saveOrUpdateAlertRule } from '/@/api/alertrule/alertRuleApi';
import type { TagDefinition } from '/@/types/tag';
const props = defineProps<{ open: boolean; tag?: TagDefinition }>();
const emit = defineEmits<{
    (e: 'update:open', v: boolean): void;
    (e: 'changed'): void;
    (e: 'manage-rule', code: string): void;
    (e: 'create-rule'): void;
}>();
const mode = ref('linked'),
    keyword = ref(''),
    rows = ref<any[]>([]),
    pageNo = ref(1),
    total = ref(0),
    loading = ref(false),
    failed = ref(false),
    pending = ref(false);
let version = 0,
    session = 0;
watch(
    () => [props.open, props.tag?.tagCode] as const,
    () => {
        version++;
        session++;
        pending.value = false;
        rows.value = [];
        if (props.open) {
            mode.value = 'linked';
            pageNo.value = 1;
            void load();
        }
    },
    { immediate: true, flush: 'sync' }
);
onBeforeUnmount(() => {
    version++;
    session++;
});
/** 关闭时使查询和关联操作会话同时失效。 */
function close() {
    version++;
    session++;
    emit('update:open', false);
}
/** 在已关联规则和同类型已有规则之间切换，复用现有规则分页接口。 */
async function load() {
    if (!props.open || !props.tag) return;
    const current = ++version;
    loading.value = true;
    failed.value = false;
    try {
        const result =
            mode.value === 'linked'
                ? await queryTagRules(props.tag.tagCode, pageNo.value)
                : await queryAlertRulePage({
                        targetType: props.tag.targetType,
                        ruleType: 'METRIC',
                        keyword: keyword.value,
                        pageNo: pageNo.value,
                        pageSize: 20,
                    });
        if (current !== version) return;
        rows.value = result.records;
        total.value = result.total;
    } catch {
        if (current === version) failed.value = true;
    } finally {
        if (current === version) loading.value = false;
    }
}
/** 读取最新完整规则，经影响确认后回传配置版本保存标签输出。 */
async function link(row: any) {
    if (!props.tag || pending.value) return;
    const current = session,
        tag = props.tag;
    pending.value = true;
    try {
        const rule = await getAlertRule(row.ruleCode);
        if (current !== session) return;
        await ElMessageBox.confirm(
            `将「${rule.ruleName}」的标签输出设为「${tag.tagName}」，影响全部 ${
                rule.targetCount || 0
            } 个已绑定标的。已有其他标签输出将被替换。`,
            '关联共享规则'
        );
        if (current !== session) return;
        // 只替换标签输出，回传完整条件和版本以保护共享规则的其他配置。
        await saveOrUpdateAlertRule({
            ruleCode: rule.ruleCode,
            ruleName: rule.ruleName,
            ruleType: 'METRIC',
            metricCode: rule.metricCode!,
            condition: rule.condition!,
            status: rule.status,
            description: rule.description,
            notificationEnabled: rule.notificationEnabled !== false,
            tagCodes: [tag.tagCode],
            expectedConfigVersion: rule.configVersion,
        });
        if (current !== session) return;
        ElMessage.success('已关联，等待计算');
        mode.value = 'linked';
        pageNo.value = 1;
        void load();
        emit('changed');
    } catch {
        /* 取消或HTTP层提示 */
    } finally {
        if (current === session) pending.value = false;
    }
}
</script>
