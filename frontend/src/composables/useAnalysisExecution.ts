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
    const pendingExecution = shallowRef<{ sequence: number; request?: Q }>();
    const saving = ref(false);
    const failure = ref('');
    let sequence = 0;
    const busy = computed(() => !!pendingExecution.value);
    const isDraftModified = computed(() => !!committed.value && analysisKey(draft()) !== analysisKey(committed.value.request));
    const identity = () => sequence;
    function begin(request?: Q) {
        const token = ++sequence;
        pendingExecution.value = { sequence: token, request: request === undefined ? undefined : copyAnalysis(request) };
        failure.value = '';
        return token;
    }
    function current(token: number) { return sequence === token; }
    function commit(token: number, context: AnalysisExecutionContext<Q>) {
        if (!current(token)) return false;
        committed.value = copyAnalysis(context);
        return true;
    }
    function finish(token: number, error?: unknown) {
        if (!current(token)) return;
        pendingExecution.value = undefined;
        if (error) failure.value = committed.value ? '本次操作失败，当前显示上次成功结果' : '本次操作失败，请重试';
    }
    function cancel() { ++sequence; pendingExecution.value = undefined; }
    onScopeDispose(cancel);
    return { committed, pendingExecution, saving, failure, busy, isDraftModified, begin, current, commit, finish, cancel, identity };
}
