import { Anchor, Group, Pagination, Select, Stack, Table, Text, Title } from '@mantine/core';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router-dom';
import { executionsApi } from '../api/executions';
import type { ExecutionStatus } from '../api/types';
import { ProblemAlert } from '../components/ProblemAlert';
import { StatusBadge } from '../components/StatusBadge';
import { formatRelative } from '../components/time';

const STATUSES: ExecutionStatus[] = ['RUNNING', 'WAITING', 'COMPLETED', 'FAILED', 'CANCELLED', 'TIMED_OUT', 'PENDING'];

export function ExecutionsPage() {
  const [params, setParams] = useSearchParams();
  const workflowId = params.get('workflowId') ?? undefined;
  const status = (params.get('status') as ExecutionStatus | null) ?? '';
  const page = Number(params.get('page') ?? '1');

  const executions = useQuery({
    queryKey: ['executions', { workflowId, status, page }],
    queryFn: () => executionsApi.list({ workflowId, status, page: page - 1, size: 25 }),
    placeholderData: keepPreviousData,
    refetchInterval: 5000,
  });

  const setParam = (key: string, value: string | null) => {
    const next = new URLSearchParams(params);
    if (value) next.set(key, value);
    else next.delete(key);
    if (key !== 'page') next.delete('page');
    setParams(next);
  };

  return (
    <Stack>
      <Title order={2}>Runs</Title>
      <Group>
        <Select placeholder="Any status" data={STATUSES} value={status || null} onChange={(v) => setParam('status', v)} clearable w={180} />
        {workflowId && (
          <Text size="sm">
            Workflow <Text span ff="monospace">{workflowId.slice(0, 8)}</Text>{' '}
            <Anchor size="sm" onClick={() => setParam('workflowId', null)}>
              (show all)
            </Anchor>
          </Text>
        )}
      </Group>
      <ProblemAlert error={executions.error} title="Could not load runs" />
      <Table striped highlightOnHover>
        <Table.Thead>
          <Table.Tr>
            <Table.Th>Run</Table.Th>
            <Table.Th>Workflow</Table.Th>
            <Table.Th>Status</Table.Th>
            <Table.Th>Current step</Table.Th>
            <Table.Th>Started by</Table.Th>
            <Table.Th>Started</Table.Th>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {executions.data?.content.map((e) => (
            <Table.Tr key={e.id}>
              <Table.Td>
                <Anchor component={Link} to={`/executions/${e.id}`} ff="monospace" size="sm">
                  {e.id.slice(0, 8)}
                </Anchor>
              </Table.Td>
              <Table.Td>
                <Anchor component={Link} to={`/workflows/${e.workflowId}`} size="sm">
                  {e.workflowName ?? e.workflowId.slice(0, 8)}
                </Anchor>
                {e.versionNumber && (
                  <Text span size="xs" c="dimmed">
                    {' '}
                    v{e.versionNumber}
                  </Text>
                )}
              </Table.Td>
              <Table.Td>
                <StatusBadge status={e.status} />
              </Table.Td>
              <Table.Td>
                <Text size="sm" ff="monospace">
                  {e.currentStepKey ?? '–'}
                </Text>
              </Table.Td>
              <Table.Td>{e.initiatedBy ?? '–'}</Table.Td>
              <Table.Td>{formatRelative(e.createdAt)}</Table.Td>
            </Table.Tr>
          ))}
          {executions.data?.content.length === 0 && (
            <Table.Tr>
              <Table.Td colSpan={6}>
                <Text c="dimmed" ta="center" py="lg">
                  No runs match.
                </Text>
              </Table.Td>
            </Table.Tr>
          )}
        </Table.Tbody>
      </Table>
      {(executions.data?.totalPages ?? 0) > 1 && (
        <Pagination total={executions.data!.totalPages} value={page} onChange={(p) => setParam('page', String(p))} />
      )}
    </Stack>
  );
}
