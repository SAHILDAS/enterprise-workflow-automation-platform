import { Anchor, Card, Group, SegmentedControl, SimpleGrid, Stack, Text, Title } from '@mantine/core';
import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { executionsApi } from '../api/executions';
import { useAuth } from '../auth/AuthProvider';
import { DecisionButtons } from '../components/DecisionButtons';
import { ProblemAlert } from '../components/ProblemAlert';
import { formatRelative } from '../components/time';

export function ApprovalsPage() {
  const auth = useAuth();
  const [scope, setScope] = useState<'mine' | 'all'>(auth.enabled ? 'mine' : 'all');
  const approvals = useQuery({
    queryKey: ['approvals', scope],
    queryFn: () => executionsApi.approvals({ assignee: scope === 'mine' ? 'me' : undefined, size: 50 }),
    refetchInterval: 10000,
  });

  return (
    <Stack>
      <Group justify="space-between">
        <Title order={2}>Approvals</Title>
        {auth.enabled && (
          <SegmentedControl
            value={scope}
            onChange={(v) => setScope(v as 'mine' | 'all')}
            data={[
              { value: 'mine', label: 'Assigned to me' },
              { value: 'all', label: 'All pending' },
            ]}
          />
        )}
      </Group>
      <ProblemAlert error={approvals.error} title="Could not load approvals" />
      {approvals.data?.content.length === 0 && (
        <Text c="dimmed" ta="center" py="xl">
          Nothing is waiting for a decision.
        </Text>
      )}
      <SimpleGrid cols={{ base: 1, md: 2 }}>
        {approvals.data?.content.map((a) => (
          <Card withBorder key={`${a.executionId}:${a.stepKey}`}>
            <Group justify="space-between" mb={4}>
              <Text fw={600}>{a.stepName}</Text>
              <Text size="xs" c="dimmed">
                requested {formatRelative(a.requestedAt)}
              </Text>
            </Group>
            <Text size="sm">
              <Anchor component={Link} to={`/workflows/${a.workflowId}`}>
                {a.workflowName}
              </Anchor>{' '}
              v{a.versionNumber} ·{' '}
              <Anchor component={Link} to={`/executions/${a.executionId}`} ff="monospace">
                run {a.executionId.slice(0, 8)}
              </Anchor>{' '}
              · started by {a.initiatedBy}
            </Text>
            {a.instructions && (
              <Text size="sm" mt="xs" style={{ whiteSpace: 'pre-wrap' }}>
                {a.instructions}
              </Text>
            )}
            <Text size="xs" c="dimmed" mt="xs">
              {a.assignees.length ? `Assigned to ${a.assignees.join(', ')}` : 'Anyone with approval rights may decide'}
              {a.expiresAt && ` · expires ${formatRelative(a.expiresAt)}`}
            </Text>
            <Stack gap={0} mt="sm">
              <DecisionButtons executionId={a.executionId} stepKey={a.stepKey} />
            </Stack>
          </Card>
        ))}
      </SimpleGrid>
    </Stack>
  );
}
