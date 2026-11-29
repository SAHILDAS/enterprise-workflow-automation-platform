import { Button, Group, Textarea } from '@mantine/core';
import { notifications } from '@mantine/notifications';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { executionsApi } from '../api/executions';
import { ProblemAlert } from './ProblemAlert';

export function DecisionButtons({ executionId, stepKey }: { executionId: string; stepKey: string }) {
  const [comment, setComment] = useState('');
  const queryClient = useQueryClient();
  const decide = useMutation({
    mutationFn: (decision: 'approve' | 'reject') => executionsApi.decide(executionId, stepKey, decision, comment || undefined),
    onSuccess: (_, decision) => {
      notifications.show({ color: decision === 'approve' ? 'green' : 'orange', message: decision === 'approve' ? 'Approved' : 'Rejected' });
      queryClient.invalidateQueries({ queryKey: ['execution', executionId] });
      queryClient.invalidateQueries({ queryKey: ['approvals'] });
    },
  });
  return (
    <>
      <Textarea placeholder="Comment (optional)" autosize minRows={1} value={comment} onChange={(e) => setComment(e.currentTarget.value)} maxLength={2000} />
      <Group mt="xs">
        <Button size="xs" color="green" loading={decide.isPending && decide.variables === 'approve'} onClick={() => decide.mutate('approve')}>
          Approve
        </Button>
        <Button size="xs" color="red" variant="light" loading={decide.isPending && decide.variables === 'reject'} onClick={() => decide.mutate('reject')}>
          Reject
        </Button>
      </Group>
      <ProblemAlert error={decide.error} title="Decision not recorded" />
    </>
  );
}
