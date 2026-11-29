import { Anchor, Button, Group, Modal, Pagination, Select, Stack, Table, Text, TextInput, Textarea, Title } from '@mantine/core';
import { useDebouncedValue, useDisclosure } from '@mantine/hooks';
import { notifications } from '@mantine/notifications';
import { IconPlus, IconSearch } from '@tabler/icons-react';
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ApiError } from '../api/client';
import type { WorkflowStatus } from '../api/types';
import { workflowsApi } from '../api/workflows';
import { ProblemAlert } from '../components/ProblemAlert';
import { StatusBadge } from '../components/StatusBadge';
import { formatRelative } from '../components/time';

export function WorkflowsPage() {
  const [search, setSearch] = useState('');
  const [debouncedSearch] = useDebouncedValue(search, 300);
  const [status, setStatus] = useState<WorkflowStatus | ''>('');
  const [page, setPage] = useState(1);
  const [createOpen, createModal] = useDisclosure(false);

  const workflows = useQuery({
    queryKey: ['workflows', debouncedSearch, status, page],
    queryFn: () => workflowsApi.list({ q: debouncedSearch, status, page: page - 1, size: 20 }),
    placeholderData: keepPreviousData,
  });

  return (
    <Stack>
      <Group justify="space-between">
        <Title order={2}>Workflows</Title>
        <Button leftSection={<IconPlus size={16} />} onClick={createModal.open}>
          New workflow
        </Button>
      </Group>
      <Group>
        <TextInput
          placeholder="Search by name"
          leftSection={<IconSearch size={16} />}
          value={search}
          onChange={(e) => {
            setSearch(e.currentTarget.value);
            setPage(1);
          }}
          w={280}
        />
        <Select
          placeholder="Any status"
          data={['DRAFT', 'ACTIVE', 'INACTIVE', 'ARCHIVED']}
          value={status || null}
          onChange={(v) => {
            setStatus((v as WorkflowStatus) ?? '');
            setPage(1);
          }}
          clearable
          w={180}
        />
      </Group>
      <ProblemAlert error={workflows.error} title="Could not load workflows" />
      <Table striped highlightOnHover verticalSpacing="sm">
        <Table.Thead>
          <Table.Tr>
            <Table.Th>Name</Table.Th>
            <Table.Th>Status</Table.Th>
            <Table.Th>Active version</Table.Th>
            <Table.Th>Runs</Table.Th>
            <Table.Th>Last run</Table.Th>
            <Table.Th>Updated</Table.Th>
          </Table.Tr>
        </Table.Thead>
        <Table.Tbody>
          {workflows.data?.content.map((w) => (
            <Table.Tr key={w.id}>
              <Table.Td>
                <Anchor component={Link} to={`/workflows/${w.id}`} fw={500}>
                  {w.name}
                </Anchor>
                {w.description && (
                  <Text size="xs" c="dimmed" lineClamp={1}>
                    {w.description}
                  </Text>
                )}
              </Table.Td>
              <Table.Td>
                <StatusBadge status={w.status} />
              </Table.Td>
              <Table.Td>{w.activeVersionNumber ? `v${w.activeVersionNumber}` : '–'}</Table.Td>
              <Table.Td>
                {w.stats.runCount}
                {w.stats.failureCount > 0 && (
                  <Text span c="red" size="xs">
                    {' '}
                    ({w.stats.failureCount} failed)
                  </Text>
                )}
              </Table.Td>
              <Table.Td>
                <Group gap={6}>
                  <StatusBadge status={w.stats.lastRunStatus} />
                  <Text size="xs" c="dimmed">
                    {formatRelative(w.stats.lastRunAt)}
                  </Text>
                </Group>
              </Table.Td>
              <Table.Td>
                <Text size="sm">{formatRelative(w.updatedAt)}</Text>
                <Text size="xs" c="dimmed">
                  {w.updatedBy}
                </Text>
              </Table.Td>
            </Table.Tr>
          ))}
          {workflows.data?.content.length === 0 && (
            <Table.Tr>
              <Table.Td colSpan={6}>
                <Text c="dimmed" ta="center" py="lg">
                  No workflows yet. Create one to get started.
                </Text>
              </Table.Td>
            </Table.Tr>
          )}
        </Table.Tbody>
      </Table>
      {(workflows.data?.totalPages ?? 0) > 1 && (
        <Pagination total={workflows.data!.totalPages} value={page} onChange={setPage} />
      )}
      <CreateWorkflowModal opened={createOpen} onClose={createModal.close} />
    </Stack>
  );
}

function CreateWorkflowModal({ opened, onClose }: { opened: boolean; onClose: () => void }) {
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const create = useMutation({
    mutationFn: () => workflowsApi.create({ name, description: description || undefined }),
    onSuccess: (workflow) => {
      queryClient.invalidateQueries({ queryKey: ['workflows'] });
      notifications.show({ color: 'green', message: `Created ${workflow.name}` });
      onClose();
      navigate(`/workflows/${workflow.id}/versions/1`);
    },
  });
  const fieldErrors = create.error instanceof ApiError ? create.error.fieldErrors() : {};
  const nameTaken = create.error instanceof ApiError && create.error.code === 'workflow-name-taken';

  return (
    <Modal opened={opened} onClose={onClose} title="New workflow">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          create.mutate();
        }}
      >
        <Stack>
          <TextInput
            label="Name"
            required
            data-autofocus
            value={name}
            maxLength={200}
            error={fieldErrors.name ?? (nameTaken ? 'A workflow with this name already exists' : undefined)}
            onChange={(e) => setName(e.currentTarget.value)}
          />
          <Textarea
            label="Description"
            autosize
            minRows={2}
            value={description}
            onChange={(e) => setDescription(e.currentTarget.value)}
          />
          {create.error && !nameTaken && !fieldErrors.name && <ProblemAlert error={create.error} />}
          <Group justify="flex-end">
            <Button variant="default" onClick={onClose}>
              Cancel
            </Button>
            <Button type="submit" loading={create.isPending} disabled={!name.trim()}>
              Create and edit steps
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
