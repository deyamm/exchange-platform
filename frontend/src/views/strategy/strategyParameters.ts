import type { StrategyParameterDefinition } from '/@/types/strategyImplementation';

export interface ParameterIssue {
  path: string;
  message: string;
  missing: boolean;
}

/** Compare bounded decimal text without rounding through a floating point number. */
function compareDecimal(left: string, right: string): number {
  const parts = (value: string) => {
    const [whole, fraction = ''] = value.split('.');
    return { whole, fraction };
  };
  const a = parts(left);
  const b = parts(right);
  const scale = Math.max(a.fraction.length, b.fraction.length);
  const integer = (value: ReturnType<typeof parts>) =>
    BigInt(`${value.whole}${value.fraction.padEnd(scale, '0')}`);
  const x = integer(a);
  const y = integer(b);
  return x === y ? 0 : x < y ? -1 : 1;
}

/** Client feedback mirrors declaration types; the server remains authoritative for business rules. */
export function parameterIssues(
  value: unknown,
  definition: StrategyParameterDefinition,
  path: string,
): ParameterIssue[] {
  const issue = (message: string, missing = false): ParameterIssue[] => [
    { path, message, missing },
  ];
  if (value === undefined) {
    return definition.missingPolicy !== 'DEFAULT' &&
      (definition.required || definition.missingPolicy === 'REJECT')
      ? issue('请补齐此项，补齐前无法发布', true)
      : [];
  }
  if (definition.type === 'OBJECT') {
    if (!value || typeof value !== 'object' || Array.isArray(value)) return issue('须为对象');
    const fields = (definition.fields || []) as unknown as StrategyParameterDefinition[];
    const values = value as Record<string, unknown>;
    const result = fields.flatMap((field) =>
      parameterIssues(values[field.code], field, `${path}.${field.code}`),
    );
    if (Object.keys(values).some((code) => !fields.some((field) => field.code === code))) {
      result.push(...issue('包含未声明字段'));
    }
    for (const field of fields) {
      if (values[field.code] === undefined) continue;
      for (const dependency of (field.dependsOn || []) as string[]) {
        const declared = fields.find((item) => item.code === dependency);
        if (values[dependency] === undefined && declared?.missingPolicy !== 'DEFAULT') {
          result.push({ path: `${path}.${dependency}`, message: '请补齐依赖参数', missing: true });
        }
      }
    }
    return result;
  }
  if (definition.type === 'LIST') {
    if (!Array.isArray(value)) return issue('须为列表');
    const result = value.flatMap((item, index) =>
      parameterIssues(
        item,
        definition.items as unknown as StrategyParameterDefinition,
        `${path}[${index}]`,
      ),
    );
    if (
      value.length < Number(definition.minLength ?? 0) ||
      value.length > Number(definition.maxLength ?? 1000)
    ) {
      result.push(
        ...issue(`条目数量须为 ${definition.minLength ?? 0}～${definition.maxLength ?? 1000}`),
      );
    }
    return result;
  }
  if (definition.type === 'BOOLEAN') return typeof value === 'boolean' ? [] : issue('请选择是或否');
  if (definition.type === 'ENUM')
    return ((definition.options || []) as unknown[]).includes(value) ? [] : issue('请选择有效选项');
  if (definition.type === 'STRING') {
    if (typeof value !== 'string') return issue('须为文本');
    const length = [...value].length;
    return length < Number(definition.minLength ?? 0) ||
      length > Number(definition.maxLength ?? 1000)
      ? issue(`长度须为 ${definition.minLength ?? 0}～${definition.maxLength ?? 1000}`)
      : [];
  }
  if (
    definition.type === 'INTEGER' &&
    (typeof value !== 'number' || !Number.isSafeInteger(value))
  ) {
    return issue('须为安全整数');
  }
  if (
    definition.type === 'DECIMAL' &&
    (typeof value !== 'string' ||
      value.length > 128 ||
      !/^-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?$/.test(value))
  ) {
    return issue('请输入十进制数，例如 0.25');
  }
  if (definition.min !== undefined && compareDecimal(String(value), String(definition.min)) < 0)
    return issue(`不得小于 ${definition.min}`);
  if (definition.max !== undefined && compareDecimal(String(value), String(definition.max)) > 0)
    return issue(`不得大于 ${definition.max}`);
  return [];
}

/** New list rows start empty rather than silently inheriting 0, false or the first enum option. */
export function emptyParameter(definition: StrategyParameterDefinition): unknown {
  if (definition.type === 'OBJECT') return {};
  if (definition.type === 'LIST') return [];
  if (definition.type === 'BOOLEAN' || definition.type === 'INTEGER' || definition.type === 'ENUM')
    return null;
  return '';
}
