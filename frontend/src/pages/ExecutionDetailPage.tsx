import { Alert, Anchor, Badge, Button, Card, Grid, Group, Stack, Table, Text, Timeline, Title } from '@mantine/core';
import { modals } from '@mantine/modals';
import { notifications } from '@mantine/notifications';
import { IconPlayerStop, IconRefresh } from '@tabler/icons-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useParams } from 'react-router-dom';
import { ACTIVE_STATUSES, executionsApi } from '../api/executions';
import { DecisionButtons } from '../components/DecisionButtons';
import { JsonBlock } from '../components/JsonBlock';
import { ProblemAlert } from '../components/ProblemAlert';
import { StatusBadge } from '../components/StatusBadge';
import { formatDateTime, formatRelative } from '../components/time';

export function ExecutionDetailPage() {
  const { executionId = '' } = useParams();
  const queryClient = useQueryClient();

  const detail = useQuery({
    queryKey: ['execution', executionId],
    queryFn: () => executionsApi.get(executionId),
    // Poll while the run is still moving.
    refetchInterval: (query) => (query.state.data && ACTIVE_STATUSES.includes(query.state.data.execution.status) ? 2000 : false),
  });
  const timeline = useQuery({
    queryKey: ['execution', executionId, 'timeline', detail.data?.execution.version],
    queryFn: () => executionsApi.timeline(executionId),
    enabled: !!detail.data,
  });

  const refresh = () => queryClient.invalidateQueries({ queryKey: ['execution', executionId] });
  const cancel = useMutation({
    mutationFn: () => executionsApi.cancel(executionId),
    onSuccess: () => {
      notifications.show({ message: 'Run cancelled' });
      refresh();
    },
  });
  const retry = useMutation({
    mutationFn: () => executionsApi.retry(executionId),
    onSuccess: () => {
      notifications.show({ color: 'green', message: 'Retrying from the failed step' });
      refresh();
    },
  });

  if (detail.isLoading) return <Text>Loading…</Text>;
  if (detail.error || !detail.data) return <ProblemAlert error={detail.error} title="Could not load run" />;
  const { execution: e, steps } = detail.data;
  const active = ACTIVE_STATUSES.includes(e.status);

  return (
    <Stack>
      <Group justify="space-between" align="flex-start">
        <div>
          <Anchor component={Link} to={`/workflows/${e.workflowId}`} size="sm">
            ← {e.workflowName ?? 'Workflow'} {e.versionNumber ? `v${e.versionNumber}` : ''}
          </Anchor>
          <Group gap="sm">
            <Title order={2} ff="monospace">
              Run {e.id.slice(0, 8)}
            </Title>
            <StatusBadge status={e.status} />
            {e.legacy && <Badge color="gray">legacy record</Badge>}
          </Group>
          <Text size="xs" c="dimmed">
            Started {formatDateTime(e.startedAt ?? e.createdAt)} by {e.initiatedBy ?? 'unknown'}
            {e.completedAt && ` · finished ${formatRelative(e.completedAt)}`}
            {active && e.deadlineAt && ` · times out ${formatRelative(e.deadlineAt)}`}
          </Text>
        </div>
        <Group>
          {(e.status === 'FAILED' || e.status === 'TIMED_OUT') && !e.legacy && (
            <Button leftSection={<IconRefresh size={16} />} onClick={() => retry.mutate()} loading={retry.isPending}>
              Retry from failed step
            </Button>
          )}
          {active && (
            <Button
              color="red"
              variant="light"
              leftSection={<IconPlayerStop size={16} />}
              loading={cancel.isPending}
              onClick={() =>
                modals.openConfirmModal({
                  title: 'Cancel this run?',
                  children: <Text size="sm">A step that is already running will finish, but its result is discarded.</Text>,
                  labels: { confirm: 'Cancel run', cancel: 'Keep running' },
                  confirmProps: { color: 'red' },
                  onConfirm: () => cancel.mutate(),
                })
              }
            >
              Cancel
            </Button>
          )}
        </Group>
      </Group>
      <ProblemAlert error={cancel.error ?? retry.error} />
      {e.errorMessage && (
        <Alert color={e.status === 'CANCELLED' ? 'gray' : 'red'} title={e.status === 'CANCELLED' ? 'Cancelled' : 'Failed'}>
          {e.errorMessage}
        </Alert>
      )}

      <Grid>
        <Grid.Col span={{ base: 12, lg: 8 }}>
          <Card withBorder>
            <Title order={4} mb="sm">
              Steps
            </Title>
            <Table verticalSpacing="sm">
              <Table.Thead>
                <Table.Tr>
                  <Table.Th>#</Table.Th>
                  <Table.Th>Step</Table.Th>
                  <Table.Th w={150}>Status</Table.Th>
                  <Table.Th>Attempt</Table.Th>
                  <Table.Th>Details</Table.Th>
                </Table.Tr>
              </Table.Thead>
              <Table.Tbody>
                {steps.map((s) => (
                  <Table.Tr key={s.id}>
                    <Table.Td>{s.sequence + 1}</Table.Td>
                    <Table.Td>
                      <Text size="sm" fw={500}>
                        {s.stepName}
                      </Text>
                      <Text size="xs" c="dimmed" ff="monospace">
                        {s.stepKey} · {s.stepType}
                      </Text>
                    </Table.Td>
                    <Table.Td>
                      <StatusBadge status={s.status} />
                      {s.nextRunAt && !['COMPLETED', 'FAILED', 'CANCELLED'].includes(s.status) && (
                        <Text size="xs" c="dimmed">
                          next {formatRelative(s.nextRunAt)}
                        </Text>
                      )}
                    </Table.Td>
                    <Table.Td>{s.attempt}</Table.Td>
                    <Table.Td maw={420}>
                      {s.errorMessage && (
                        <Text size="xs" c="red" mb={4}>
                          {s.errorMessage}
                        </Text>
                      )}
                      {s.status === 'WAITING_APPROVAL' && s.stepKey && (
                        <>
                          {s.approval && s.approval.assignees.length > 0 && (
                            <Text size="xs" mb={4}>
                              Assigned to {s.approval.assignees.join(', ')}
                            </Text>
                          )}
                          <DecisionButtons executionId={e.id} stepKey={s.stepKey} />
                        </>
                      )}
                      {s.approval?.decision && (
                        <Text size="xs">
                          {s.approval.decision.toLowerCase()} by {s.approval.decidedBy}
                          {s.approval.comment ? `: “${s.approval.comment}”` : ''}
                        </Text>
                      )}
                      {s.output !== null && s.status === 'COMPLETED' && <JsonBlock value={s.output} maxHeight={160} />}
                    </Table.Td>
                  </Table.Tr>
                ))}
              </Table.Tbody>
            </Table>
          </Card>
          <Grid mt="md">
            <Grid.Col span={{ base: 12, md: 6 }}>
              <Card withBorder>
                <Text fw={500} mb="xs">
                  Input
                </Text>
                <JsonBlock value={e.input} />
              </Card>
            </Grid.Col>
            <Grid.Col span={{ base: 12, md: 6 }}>
              <Card withBorder>
                <Text fw={500} mb="xs">
                  Output
                </Text>
                <JsonBlock value={e.output} />
              </Card>
            </Grid.Col>
          </Grid>
        </Grid.Col>
        <Grid.Col span={{ base: 12, lg: 4 }}>
          <Card withBorder>
            <Title order={4} mb="sm">
              Timeline
            </Title>
            <Timeline bulletSize={14} lineWidth={2} active={(timeline.data?.length ?? 0) - 1}>
              {timeline.data?.map((t) => (
                <Timeline.Item key={t.id} title={t.type.replace(/([a-z])([A-Z])/g, '$1 $2')}>
                  <Text size="xs">{t.message}</Text>
                  <Text size="xs" c="dimmed">
                    {formatDateTime(t.occurredAt)}
                    {t.actor && !t.actor.startsWith('system:') ? ` · ${t.actor}` : ''}
                  </Text>
                </Timeline.Item>
              ))}
            </Timeline>
          </Card>
        </Grid.Col>
      </Grid>
    </Stack>
  );
}
