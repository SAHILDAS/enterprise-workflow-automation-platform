import { Anchor, Badge, Button, Card, Group, Menu, Stack, Table, Text, Title } from '@mantine/core';
import { useDisclosure } from '@mantine/hooks';
import { modals } from '@mantine/modals';
import { notifications } from '@mantine/notifications';
import { IconArchive, IconChevronDown, IconPlayerPause, IconPlayerPlay, IconPlus } from '@tabler/icons-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { executionsApi } from '../api/executions';
import { workflowsApi } from '../api/workflows';
import { ProblemAlert } from '../components/ProblemAlert';
import { RunWorkflowModal } from '../components/RunWorkflowModal';
import { StatusBadge } from '../components/StatusBadge';
import { formatDateTime, formatRelative } from '../components/time';

export function WorkflowDetailPage() {
  const { workflowId = '' } = useParams();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [runOpen, runModal] = useDisclosure(false);

  const workflow = useQuery({ queryKey: ['workflow', workflowId], queryFn: () => workflowsApi.get(workflowId).then((r) => r.data) });
  const versions = useQuery({ queryKey: ['versions', workflowId], queryFn: () => workflowsApi.versions(workflowId) });
  const runs = useQuery({
    queryKey: ['executions', { workflowId }],
    queryFn: () => executionsApi.list({ workflowId, size: 10 }),
  });

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['workflow', workflowId] });
    queryClient.invalidateQueries({ queryKey: ['versions', workflowId] });
    queryClient.invalidateQueries({ queryKey: ['workflows'] });
  };
  const lifecycle = useMutation({
    mutationFn: async (action: { kind: 'activate'; version?: number } | { kind: 'deactivate' | 'archive' }) => {
      if (action.kind === 'activate') return workflowsApi.activate(workflowId, action.version);
      if (action.kind === 'deactivate') return workflowsApi.deactivate(workflowId);
      return workflowsApi.archive(workflowId);
    },
    onSuccess: (w) => {
      notifications.show({ color: 'green', message: `${w.name} is now ${w.status.toLowerCase()}` });
      refresh();
    },
  });
  const newDraft = useMutation({
    mutationFn: () => workflowsApi.createDraft(workflowId),
    onSuccess: (draft) => {
      refresh();
      navigate(`/workflows/${workflowId}/versions/${draft.version.versionNumber}`);
    },
  });

  if (workflow.isLoading) return <Text>Loading…</Text>;
  if (workflow.error || !workflow.data) return <ProblemAlert error={workflow.error} title="Could not load workflow" />;
  const w = workflow.data;
  const draft = versions.data?.find((v) => v.status === 'DRAFT');
  const archived = w.status === 'ARCHIVED';

  return (
    <Stack>
      <Group justify="space-between" align="flex-start">
        <div>
          <Group gap="sm">
            <Title order={2}>{w.name}</Title>
            <StatusBadge status={w.status} />
            {w.activeVersionNumber && <Badge variant="outline">runs v{w.activeVersionNumber}</Badge>}
          </Group>
          {w.description && <Text c="dimmed">{w.description}</Text>}
          <Text size="xs" c="dimmed" mt={4}>
            Created {formatDateTime(w.createdAt)} by {w.createdBy ?? 'unknown'} · updated {formatRelative(w.updatedAt)}
          </Text>
        </div>
        <Group>
          <Button leftSection={<IconPlayerPlay size={16} />} disabled={w.status !== 'ACTIVE'} onClick={runModal.open}>
            Run
          </Button>
          {!archived && (
            <Menu position="bottom-end">
              <Menu.Target>
                <Button variant="default" rightSection={<IconChevronDown size={14} />} loading={lifecycle.isPending}>
                  Lifecycle
                </Button>
              </Menu.Target>
              <Menu.Dropdown>
                {w.status !== 'ACTIVE' && (
                  <Menu.Item leftSection={<IconPlayerPlay size={14} />} onClick={() => lifecycle.mutate({ kind: 'activate' })}>
                    Activate latest published
                  </Menu.Item>
                )}
                {w.status === 'ACTIVE' && (
                  <Menu.Item leftSection={<IconPlayerPause size={14} />} onClick={() => lifecycle.mutate({ kind: 'deactivate' })}>
                    Deactivate
                  </Menu.Item>
                )}
                <Menu.Item
                  color="red"
                  leftSection={<IconArchive size={14} />}
                  onClick={() =>
                    modals.openConfirmModal({
                      title: `Archive ${w.name}?`,
                      children: <Text size="sm">Archiving is permanent. Runs in progress will finish; no new runs can start.</Text>,
                      labels: { confirm: 'Archive', cancel: 'Keep' },
                      confirmProps: { color: 'red' },
                      onConfirm: () => lifecycle.mutate({ kind: 'archive' }),
                    })
                  }
                >
                  Archive
                </Menu.Item>
              </Menu.Dropdown>
            </Menu>
          )}
        </Group>
      </Group>
      <ProblemAlert error={lifecycle.error ?? newDraft.error} />

      <Card withBorder>
        <Group justify="space-between" mb="sm">
          <Title order={4}>Versions</Title>
          {!archived &&
            (draft ? (
              <Button size="xs" component={Link} to={`/workflows/${w.id}/versions/${draft.versionNumber}`}>
                Edit draft v{draft.versionNumber}
              </Button>
            ) : (
              <Button size="xs" variant="light" leftSection={<IconPlus size={14} />} loading={newDraft.isPending} onClick={() => newDraft.mutate()}>
                New draft
              </Button>
            ))}
        </Group>
        <Table>
          <Table.Thead>
            <Table.Tr>
              <Table.Th>Version</Table.Th>
              <Table.Th>Status</Table.Th>
              <Table.Th>Steps</Table.Th>
              <Table.Th>Note</Table.Th>
              <Table.Th>Published</Table.Th>
              <Table.Th />
            </Table.Tr>
          </Table.Thead>
          <Table.Tbody>
            {versions.data?.map((v) => (
              <Table.Tr key={v.id}>
                <Table.Td>
                  <Anchor component={Link} to={`/workflows/${w.id}/versions/${v.versionNumber}`}>
                    v{v.versionNumber}
                  </Anchor>
                  {v.active && (
                    <Badge ml="xs" size="xs" color="green">
                      active
                    </Badge>
                  )}
                </Table.Td>
                <Table.Td>
                  <StatusBadge status={v.status} />
                </Table.Td>
                <Table.Td>{v.stepCount}</Table.Td>
                <Table.Td>
                  <Text size="sm" lineClamp={1}>
                    {v.changeNote ?? '–'}
                  </Text>
                </Table.Td>
                <Table.Td>
                  {v.publishedAt ? `${formatRelative(v.publishedAt)} by ${v.publishedBy ?? 'unknown'}` : '–'}
                </Table.Td>
                <Table.Td>
                  {v.status !== 'DRAFT' && !v.active && !archived && (
                    <Button size="compact-xs" variant="subtle" onClick={() => lifecycle.mutate({ kind: 'activate', version: v.versionNumber })}>
                      Make active
                    </Button>
                  )}
                </Table.Td>
              </Table.Tr>
            ))}
          </Table.Tbody>
        </Table>
      </Card>

      <Card withBorder>
        <Group justify="space-between" mb="sm">
          <Title order={4}>Recent runs</Title>
          <Anchor component={Link} to={`/executions?workflowId=${w.id}`} size="sm">
            All runs
          </Anchor>
        </Group>
        <ProblemAlert error={runs.error} title="Could not load runs" />
        <Table>
          <Table.Tbody>
            {runs.data?.content.map((r) => (
              <Table.Tr key={r.id}>
                <Table.Td>
                  <Anchor component={Link} to={`/executions/${r.id}`} ff="monospace" size="sm">
                    {r.id.slice(0, 8)}
                  </Anchor>
                </Table.Td>
                <Table.Td>
                  <StatusBadge status={r.status} />
                </Table.Td>
                <Table.Td>v{r.versionNumber ?? '?'}</Table.Td>
                <Table.Td>{r.initiatedBy}</Table.Td>
                <Table.Td>{formatRelative(r.createdAt)}</Table.Td>
              </Table.Tr>
            ))}
            {runs.data?.content.length === 0 && (
              <Table.Tr>
                <Table.Td>
                  <Text c="dimmed" size="sm">
                    No runs yet.
                  </Text>
                </Table.Td>
              </Table.Tr>
            )}
          </Table.Tbody>
        </Table>
      </Card>
      <RunWorkflowModal workflow={w} opened={runOpen} onClose={runModal.close} />
    </Stack>
  );
}
