<template>
    <div class="aw">
        <header class="aw-heading">
            <slot name="header" />
        </header>
        <section class="aw-panel" :class="{ 'aw-maximized': maximized }" :inert="disabled || undefined">
            <div class="aw-panel-header">
                <strong>{{ configTitle }}</strong>
                <div class="aw-tools">
                    <el-button link @click="toggleMax">{{ maximized ? '退出全屏' : '最大化' }}</el-button>
                    <el-button link :aria-expanded="!collapsed" @click="toggleCollapse">
                        {{ collapsed ? '展开配置' : '收起配置' }}
                    </el-button>
                </div>
            </div>
            <!-- 使用 v-show 保留配置控件实例及其状态，避免收起时重新加载指标能力。 -->
            <div v-show="!collapsed" class="aw-config">
                <div v-if="$slots.basic" class="aw-basic">
                    <slot name="basic" />
                </div>
                <div class="aw-content" :style="maximized ? undefined : { height: height + 'px' }">
                    <slot name="configuration" />
                </div>
            </div>
            <div v-if="collapsed" class="aw-summary">
                <slot name="summary">配置已收起，展开后可继续编辑。</slot>
            </div>
            <footer class="aw-actions">
                <slot name="actions" />
            </footer>
            <div v-if="!collapsed && !maximized" class="aw-resize">
                <label>
                    配置区高度
                    <input v-model.number="height" type="range" min="220" max="720" step="20" />
                </label>
            </div>
        </section>
        <section class="aw-panel aw-result">
            <div class="aw-panel-header">
                <slot name="result-header" />
            </div>
            <div class="aw-result-body">
                <slot name="result" />
            </div>
            <footer v-if="$slots['result-footer']" class="aw-result-footer">
                <slot name="result-footer" />
            </footer>
        </section>
    </div>
</template>

<script setup lang="ts">
import { ref } from 'vue';
defineProps<{ configTitle: string; disabled?: boolean }>();
// 布局状态由工作台独立维护，不参与请求参数和业务校验。
const collapsed = ref(false);
const maximized = ref(false);
const height = ref(360);

/** 切换配置区最大化状态，同时确保配置内容展开。 */
function toggleMax() {
    maximized.value = !maximized.value;
    collapsed.value = false;
}

/** 切换配置区折叠状态，折叠与最大化互斥。 */
function toggleCollapse() {
    collapsed.value = !collapsed.value;
    maximized.value = false;
}
</script>

<style src="./analysis.scss" lang="scss"></style>