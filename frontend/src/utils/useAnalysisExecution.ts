import { computed, onScopeDispose, ref, shallowRef } from 'vue';
import type { AnalysisExecutionContext } from '/@/types/analysisExecution';

/** DTO copies also unwrap Vue proxies; no response/request array is shared with the editable draft. */
export function copyAnalysis<T>(value: T): T { return JSON.parse(JSON.stringify(value)); }
export function analysisKey(value: any): string {
    if (value?.conditionGroups) {
        const { sortMetricCode, sortDirection, ...params } = value;
        value = params;
    }
    return JSON.stringify(value, (_key, item) => item && typeof item === 'object' && !Array.isArray(item)
        ? Object.fromEntries(Object.keys(item).sort().filter(key => item[key] != null).map(key => [key, item[key]])) : item);
}
export function useAnalysisExecution<Q>(draft: () => Q | undefined) {
    const committed = shallowRef<AnalysisExecutionContext<Q>>();
    const busy = ref(false);
    const saving = ref(false);
    const failure = ref('');
    let sequence = 0;
    const isDraftModified = computed(() => !!committed.value && analysisKey(draft()) !== analysisKey(committed.value.request));
    const identity = () => sequence;
    function begin() {
        const token = ++sequence;
        busy.value = true;
        failure.value = '';
        return token;
    }
    function current(token: number) { return sequence === token; }
    function commit(token: number, context: AnalysisExecutionContext<Q>) {
        if (!current(token)) return false;
        if (!context || context.schemaVersion !== 2 || !context.request || !context.displayMetadata) throw new Error('分析返回缺少 V2 执行上下文');
        committed.value = copyAnalysis(context);
        return true;
    }
    function finish(token: number, error?: unknown) {
        if (!current(token)) return;
        busy.value = false;
        if (error) failure.value = committed.value ? '本次操作失败，当前显示上次成功结果' : '本次操作失败，请重试';
    }
    function cancel() { ++sequence; busy.value = false; }
    onScopeDispose(cancel);
    return { committed, saving, failure, busy, isDraftModified, begin, current, commit, finish, cancel, identity };
}
