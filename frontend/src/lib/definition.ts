import type { FieldProblem, JsonObject, StepDefinition, StepType } from '../api/types';

export interface StepTypeInfo {
  type: StepType;
  label: string;
  description: string;
  defaultConfig: JsonObject | null;
  color: string;
}

export const STEP_TYPES: StepTypeInfo[] = [
  {
    type: 'HTTP',
    label: 'HTTP request',
    description: 'Call an API. The response status and body become the step output.',
    defaultConfig: { method: 'GET', url: 'https://' },
    color: 'blue',
  },
  {
    type: 'APPROVAL',
    label: 'Approval',
    description: 'Pause until someone approves or rejects.',
    defaultConfig: { assignees: [], instructions: '' },
    color: 'grape',
  },
  {
    type: 'CONDITION',
    label: 'Condition',
    description: 'Branch on values from the input or earlier steps.',
    defaultConfig: null,
    color: 'orange',
  },
  {
    type: 'DELAY',
    label: 'Delay',
    description: 'Wait for a fixed time (ISO-8601, e.g. PT10M).',
    defaultConfig: { duration: 'PT5M' },
    color: 'gray',
  },
  {
    type: 'NOTIFICATION',
    label: 'Notification',
    description: 'Write to the log or post to a webhook.',
    defaultConfig: { channel: 'LOG', message: '' },
    color: 'teal',
  },
];

export const stepTypeInfo = (type: StepType): StepTypeInfo => STEP_TYPES.find((t) => t.type === type) ?? STEP_TYPES[0];

const KEY_PATTERN = /^[a-z][a-z0-9_-]{0,63}$/;

export function isValidKey(key: string): boolean {
  return KEY_PATTERN.test(key);
}

/** A key like "http_2" that is not used yet. */
export function uniqueKey(base: string, steps: StepDefinition[]): string {
  const prefix = base.toLowerCase().replace(/[^a-z0-9_-]/g, '_').replace(/^[^a-z]+/, '') || 'step';
  const used = new Set(steps.map((s) => s.key));
  for (let i = 1; ; i++) {
    const candidate = `${prefix}_${i}`;
    if (!used.has(candidate)) return candidate;
  }
}

export function newStep(type: StepType, steps: StepDefinition[]): StepDefinition {
  const info = stepTypeInfo(type);
  return {
    key: uniqueKey(type, steps),
    name: info.label,
    type,
    config: info.defaultConfig ? structuredClone(info.defaultConfig) : null,
    retryPolicy: null,
    timeoutSeconds: null,
    next: null,
    branches: type === 'CONDITION' ? [{ when: 'input.amount > 1000', next: '' }] : [],
  };
}

/**
 * Appends a step. When the current last step has no successor yet, it is linked to the new
 * one, so building a straight-line workflow needs no manual wiring.
 */
export function appendStep(steps: StepDefinition[], step: StepDefinition): StepDefinition[] {
  const result = steps.map((s) => ({ ...s }));
  const last = result[result.length - 1];
  if (last && !last.next && last.type !== 'CONDITION') {
    last.next = step.key;
  }
  return [...result, step];
}

export function moveStep(steps: StepDefinition[], index: number, delta: -1 | 1): StepDefinition[] {
  const target = index + delta;
  if (target < 0 || target >= steps.length) return steps;
  const result = [...steps];
  [result[index], result[target]] = [result[target], result[index]];
  return result;
}

/** Removes a step and clears every reference to it. */
export function removeStep(steps: StepDefinition[], index: number): StepDefinition[] {
  const removed = steps[index]?.key;
  return steps
    .filter((_, i) => i !== index)
    .map((s) => ({
      ...s,
      next: s.next === removed ? null : s.next,
      branches: s.branches.map((b) => (b.next === removed ? { ...b, next: '' } : b)),
    }));
}

/** Renames a key everywhere it is referenced. */
export function renameKey(steps: StepDefinition[], from: string, to: string): StepDefinition[] {
  return steps.map((s) => ({
    ...s,
    key: s.key === from ? to : s.key,
    next: s.next === from ? to : s.next,
    branches: s.branches.map((b) => (b.next === from ? { ...b, next: to } : b)),
  }));
}

/** Problems for one step, with the "steps[i]." prefix stripped. */
export function problemsForStep(problems: FieldProblem[], index: number): FieldProblem[] {
  const prefix = `steps[${index}]`;
  return problems
    .filter((p) => p.field === prefix || p.field.startsWith(`${prefix}.`))
    .map((p) => ({ ...p, field: p.field === prefix ? '' : p.field.slice(prefix.length + 1) }));
}

/** Problems that are not about a particular step. */
export function generalProblems(problems: FieldProblem[]): FieldProblem[] {
  return problems.filter((p) => !p.field.startsWith('steps['));
}

export interface FlowLayout {
  nodes: { id: string; label: string; type: StepType; x: number; y: number }[];
  edges: { id: string; source: string; target: string; label?: string }[];
}

/** Layered left-to-right layout: column = longest path from the first step. */
export function layoutFlow(steps: StepDefinition[]): FlowLayout {
  const keys = new Set(steps.map((s) => s.key));
  const edges: FlowLayout['edges'] = [];
  for (const step of steps) {
    step.branches.forEach((b, i) => {
      if (keys.has(b.next)) edges.push({ id: `${step.key}-b${i}`, source: step.key, target: b.next, label: b.when });
    });
    if (step.next && keys.has(step.next)) {
      edges.push({
        id: `${step.key}-next`,
        source: step.key,
        target: step.next,
        label: step.type === 'CONDITION' ? 'else' : undefined,
      });
    }
  }

  const depth = new Map<string, number>();
  if (steps.length > 0) depth.set(steps[0].key, 0);
  // Bellman-Ford style relaxation; bounded so cycles cannot loop forever.
  for (let round = 0; round < steps.length; round++) {
    let changed = false;
    for (const edge of edges) {
      const d = depth.get(edge.source);
      if (d !== undefined && (depth.get(edge.target) ?? -1) < d + 1 && d + 1 < steps.length) {
        depth.set(edge.target, d + 1);
        changed = true;
      }
    }
    if (!changed) break;
  }

  const rows = new Map<number, number>();
  const unreachableColumn = Math.max(0, ...depth.values()) + 1;
  const nodes = steps.map((step) => {
    const column = depth.get(step.key) ?? unreachableColumn;
    const row = rows.get(column) ?? 0;
    rows.set(column, row + 1);
    return { id: step.key, label: step.name, type: step.type, x: column * 240, y: row * 110 };
  });
  return { nodes, edges };
}
