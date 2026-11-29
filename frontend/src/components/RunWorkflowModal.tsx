import { Button, Group, JsonInput, Modal, Stack, Text } from '@mantine/core';
import { notifications } from '@mantine/notifications';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { executionsApi } from '../api/executions';
import type { JsonObject, Workflow } from '../api/types';
import { ProblemAlert } from './ProblemAlert';

export function RunWorkflowModal({ workflow, opened, onClose }: { workflow: Workflow; opened: boolean; onClose: () => void }) {
  const [input, setInput] = useState('{\n  \n}');
  // One key per dialog: double-clicking Run, or retrying after a timeout, never starts two runs.
  const [idempotencyKey, setIdempotencyKey] = useState(() => crypto.randomUUID());
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  let parsed: JsonObject | null = null;
  let parseError: string | undefined;
  try {
    const value = input.trim() ? JSON.parse(input) : {};
    if (value === null || typeof value !== 'object' || Array.isArray(value)) parseError = 'Input must be a JSON object';
    else parsed = value as JsonObject;
  } catch {
    parseError = 'Not valid JSON';
  }

  const start = useMutation({
    mutationFn: () => executionsApi.start(workflow.id, parsed ?? {}, idempotencyKey),
    onSuccess: (execution) => {
      notifications.show({ color: 'green', message: `Run started for ${workflow.name}` });
      queryClient.invalidateQueries({ queryKey: ['executions'] });
      setIdempotencyKey(crypto.randomUUID());
      onClose();
      navigate(`/executions/${execution.id}`);
    },
  });

  return (
    <Modal opened={opened} onClose={onClose} title={`Run ${workflow.name}`} size="lg">
      <Stack>
        <Text size="sm" c="dimmed">
          Runs version {workflow.activeVersionNumber}. Steps can read these values as{' '}
          <Text span ff="monospace">{'{{input.field}}'}</Text>.
        </Text>
        <JsonInput
          label="Input"
          autosize
          minRows={6}
          maxRows={16}
          value={input}
          onChange={setInput}
          error={parseError}
          formatOnBlur
        />
        <ProblemAlert error={start.error} title="Could not start the run" />
        <Group justify="flex-end">
          <Button variant="default" onClick={onClose}>
            Cancel
          </Button>
          <Button onClick={() => start.mutate()} loading={start.isPending} disabled={!!parseError}>
            Run
          </Button>
        </Group>
      </Stack>
    </Modal>
  );
}
