<template>
  <el-form class="source-form" label-position="top" :disabled="saving" @submit.prevent="submit">
    <el-alert
      title="上传后生成固定实现及模板；检查只验证契约与限定样例。"
      type="info"
      :closable="false"
    />
    <el-form-item label="接入方式">
      <el-radio-group v-model="form.source">
        <el-radio label="UPLOAD">文件上传</el-radio>
        <el-radio label="DEVELOPMENT">开发端注册</el-radio>
      </el-radio-group>
    </el-form-item>
    <el-form-item label="单个 Python 文件">
      <input
        data-testid="strategy-source-file"
        type="file"
        accept=".py"
        :disabled="saving"
        @change="choose"
      />
    </el-form-item>
    <el-form-item label="实现编码"
      ><el-input v-model="form.implementationCode" maxlength="64"
    /></el-form-item>
    <el-form-item label="实现版本"
      ><el-input v-model="form.version" placeholder="1.0.0"
    /></el-form-item>
    <el-form-item label="模板编码"
      ><el-input v-model="form.templateCode" maxlength="64"
    /></el-form-item>
    <el-form-item label="模板版本"
      ><el-input v-model="form.templateVersion" placeholder="1.0.0"
    /></el-form-item>
    <el-form-item label="模板说明"
      ><el-input v-model="form.description" maxlength="1000"
    /></el-form-item>
    <el-form-item label="检查样例参数" class="wide-field">
      <el-input
        v-model="values"
        type="textarea"
        :rows="3"
        placeholder="JSON 对象；{} 使用声明的缺省值"
      />
    </el-form-item>
    <el-alert v-if="error" :title="error" type="error" :closable="false" />
    <el-form-item
      ><el-button
        data-testid="strategy-source-submit"
        type="primary"
        :loading="saving"
        @click="submit"
        >检查并登记实现及模板</el-button
      ></el-form-item
    >
  </el-form>
</template>

<script setup lang="ts">
import { onBeforeUnmount, reactive, ref } from 'vue';
import { admitStrategySource } from '/@/api/strategy/implementationApi';
import type { StrategyImplementationView } from '/@/types/strategyImplementation';

const props = defineProps<{ capability: string; detailEpoch: number }>();
const emit = defineEmits<{
  (event: 'admitted', value: StrategyImplementationView, epoch: number): void;
}>();
const form = reactive({
  source: 'UPLOAD' as 'UPLOAD' | 'DEVELOPMENT',
  implementationCode: '',
  version: '1.0.0',
  templateCode: '',
  templateVersion: '1.0.0',
  description: '',
});
const values = ref('{}');
const saving = ref(false);
const error = ref('');
let file: File | undefined;
let alive = true;

/** Capture one local file only; names never select a server filesystem location. */
function choose(event: Event): void {
  file = (event.target as HTMLInputElement).files?.[0];
  error.value = '';
}

/** Identity, metadata, capability and file are captured together before asynchronous reads. */
async function submit(): Promise<void> {
  if (saving.value) return;
  const selected = file;
  const identity = { ...form };
  const capability = props.capability;
  const epoch = props.detailEpoch;
  saving.value = true;
  error.value = '';
  try {
    if (
      !selected ||
      !/^[a-zA-Z0-9_-]{1,100}\.py$/.test(selected.name) ||
      !selected.size ||
      selected.size > 131072
    )
      throw new Error('请选择不超过 128 KiB 的单个 .py 文件，文件名只含字母、数字、下划线或连字符');
    if (!capability) throw new Error('请填写操作密钥');
    const parameters: unknown = JSON.parse(values.value);
    if (!parameters || typeof parameters !== 'object' || Array.isArray(parameters))
      throw new Error('检查参数须为 JSON 对象');
    const bytes = new Uint8Array(await selected.arrayBuffer());
    const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', bytes));
    const expectedDigest = Array.from(digest, (part) => part.toString(16).padStart(2, '0')).join(
      '',
    );
    let binary = '';
    for (const part of bytes) binary += String.fromCharCode(part);
    if (!alive) return;
    const { source, ...metadata } = identity;
    const result = await admitStrategySource(
      source,
      {
        ...metadata,
        fileName: selected.name,
        sourceBase64: btoa(binary),
        expectedDigest,
        values: parameters as Record<string, unknown>,
      },
      capability,
    );
    if (alive) emit('admitted', result.implementation, epoch);
  } catch (failure) {
    if (alive)
      error.value =
        failure instanceof Error
          ? failure.message
          : String((failure as { message?: string })?.message || '登记失败');
  } finally {
    if (alive) saving.value = false;
  }
}

onBeforeUnmount(() => {
  alive = false;
  file = undefined;
});
</script>

<style scoped>
.source-form {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 24px;
  max-width: 1000px;
}
.source-form > .el-alert,
.source-form > .wide-field,
.source-form > .el-form-item:last-child {
  grid-column: 1 / -1;
}
.source-form > .el-alert {
  margin-bottom: 20px;
}
input[type='file'] {
  width: 100%;
  min-width: 0;
  padding: 6px 0;
}
@media (max-width: 680px) {
  .source-form {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
