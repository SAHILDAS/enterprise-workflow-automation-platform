import { describe, expect, it } from 'vitest';
import type { StepDefinition } from '../api/types';
import {
  appendStep,
  generalProblems,
  isValidKey,
  layoutFlow,
  moveStep,
  newStep,
  problemsForStep,
  removeStep,
  renameKey,
  uniqueKey,
} from './definition';

const step = (key: string, next: string | null = null, extra: Partial<StepDefinition> = {}): StepDefinition => ({
  key,
  name: key,
  type: 'HTTP',
  config: { url: 'https://x' },
  retryPolicy: null,
  timeoutSeconds: null,
  next,
  branches: [],
  ...extra,
});

describe('definition helpers', () => {
  it('generates unique, valid keys', () => {
    const steps = [step('http_1'), step('http_2')];
    expect(uniqueKey('HTTP', steps)).toBe('http_3');
    expect(isValidKey(uniqueKey('HTTP', steps))).toBe(true);
    expect(isValidKey('1bad')).toBe(false);
    expect(isValidKey('Bad')).toBe(false);
  });

  it('new CONDITION steps start with one branch', () => {
    const condition = newStep('CONDITION', []);
    expect(condition.branches).toHaveLength(1);
    expect(condition.config).toBeNull();
  });

  it('appending links the previous last step', () => {
    const result = appendStep([step('a')], step('b'));
    expect(result[0].next).toBe('b');
    // An explicit "next" is never overwritten.
    expect(appendStep([step('a', 'z')], step('b'))[0].next).toBe('z');
  });

  it('removing a step clears references to it', () => {
    const steps = [
      step('a', 'b'),
      step('b'),
      step('c', null, { type: 'CONDITION', branches: [{ when: 'true', next: 'b' }] }),
    ];
    const result = removeStep(steps, 1);
    expect(result.map((s) => s.key)).toEqual(['a', 'c']);
    expect(result[0].next).toBeNull();
    expect(result[1].branches[0].next).toBe('');
  });

  it('renaming a key updates every reference', () => {
    const steps = [step('a', 'b'), step('b'), step('c', null, { branches: [{ when: 'true', next: 'b' }] })];
    const result = renameKey(steps, 'b', 'billing');
    expect(result.map((s) => s.key)).toEqual(['a', 'billing', 'c']);
    expect(result[0].next).toBe('billing');
    expect(result[2].branches[0].next).toBe('billing');
  });

  it('moves steps within bounds', () => {
    const steps = [step('a'), step('b')];
    expect(moveStep(steps, 0, 1).map((s) => s.key)).toEqual(['b', 'a']);
    expect(moveStep(steps, 0, -1)).toBe(steps);
  });

  it('groups server problems by step', () => {
    const problems = [
      { field: 'steps', message: 'empty' },
      { field: 'steps[1].config.url', message: 'required' },
      { field: 'steps[1]', message: 'unreachable' },
      { field: 'steps[10].name', message: 'not this one' },
    ];
    expect(problemsForStep(problems, 1)).toEqual([
      { field: 'config.url', message: 'required' },
      { field: '', message: 'unreachable' },
    ]);
    expect(generalProblems(problems)).toEqual([{ field: 'steps', message: 'empty' }]);
  });

  it('lays out the graph in columns by depth', () => {
    const steps = [
      step('start', 'end', { type: 'CONDITION', branches: [{ when: 'x', next: 'mid' }] }),
      step('mid', 'end'),
      step('end'),
    ];
    const layout = layoutFlow(steps);
    const x = Object.fromEntries(layout.nodes.map((n) => [n.id, n.x]));
    expect(x.start).toBe(0);
    expect(x.mid).toBeGreaterThan(x.start);
    expect(x.end).toBeGreaterThan(x.mid);
    expect(layout.edges.find((e) => e.id === 'start-next')?.label).toBe('else');
  });

  it('layout terminates on cyclic drafts', () => {
    const layout = layoutFlow([step('a', 'b'), step('b', 'a')]);
    expect(layout.nodes).toHaveLength(2);
  });
});
