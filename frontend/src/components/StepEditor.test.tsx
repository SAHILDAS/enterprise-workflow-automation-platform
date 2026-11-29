import { fireEvent, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import type { StepDefinition } from '../api/types';
import { newStep } from '../lib/definition';
import { renderWithMantine } from '../test/render';
import { StepEditor } from './StepEditor';

const http: StepDefinition = { ...newStep('HTTP', []), key: 'fetch', name: 'Fetch order' };
const notify: StepDefinition = { ...newStep('NOTIFICATION', []), key: 'notify', name: 'Notify' };

function setup(step: StepDefinition, problems = [] as { field: string; message: string }[], readOnly = false) {
  const onChange = vi.fn();
  const onRenameKey = vi.fn();
  renderWithMantine(
    <StepEditor step={step} index={0} steps={[step, notify]} problems={problems} readOnly={readOnly} onChange={onChange} onRenameKey={onRenameKey} />,
  );
  return { onChange, onRenameKey };
}

describe('StepEditor', () => {
  it('shows HTTP fields and reports edits', () => {
    const { onChange } = setup(http);
    expect(screen.getByText('Entry point')).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText('URL'), { target: { value: 'https://api.example.com/{{input.id}}' } });
    expect(onChange).toHaveBeenCalledWith(
      expect.objectContaining({ config: expect.objectContaining({ url: 'https://api.example.com/{{input.id}}' }) }),
    );
  });

  it('shows server problems next to the matching field', () => {
    setup(http, [
      { field: 'config.url', message: 'must be an absolute http(s) URL' },
      { field: '', message: "step 'fetch' can never run" },
    ]);
    expect(screen.getByText('must be an absolute http(s) URL')).toBeInTheDocument();
    expect(screen.getByText("step 'fetch' can never run")).toBeInTheDocument();
  });

  it('validates key edits and renames on blur', () => {
    const { onRenameKey } = setup(http);
    const key = screen.getByLabelText(/^Key/);
    fireEvent.change(key, { target: { value: 'Bad Key' } });
    expect(screen.getByText(/Lowercase letters/)).toBeInTheDocument();
    fireEvent.blur(key);
    expect(onRenameKey).not.toHaveBeenCalled();

    fireEvent.change(key, { target: { value: 'notify' } });
    expect(screen.getByText('Another step already uses this key')).toBeInTheDocument();

    fireEvent.change(key, { target: { value: 'fetch_order' } });
    fireEvent.blur(key);
    expect(onRenameKey).toHaveBeenCalledWith('fetch', 'fetch_order');
  });

  it('renders condition branches', () => {
    const condition: StepDefinition = { ...newStep('CONDITION', []), key: 'check', name: 'Check' };
    const { onChange } = setup(condition, [{ field: 'branches[0].next', message: "unknown step ''" }]);
    expect(screen.getByLabelText('Branch 1 condition')).toHaveValue('input.amount > 1000');
    expect(screen.getByText("unknown step ''")).toBeInTheDocument();
    fireEvent.click(screen.getByText('Add branch'));
    expect(onChange).toHaveBeenCalledWith(expect.objectContaining({ branches: expect.arrayContaining([{ when: '', next: '' }]) }));
  });

  it('is read-only for published versions', () => {
    setup(http, [], true);
    expect(screen.getByLabelText('URL')).toBeDisabled();
    expect(screen.queryByText('Add branch')).not.toBeInTheDocument();
  });
});
