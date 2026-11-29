import {
  Accordion,
  Alert,
  Anchor,
  Badge,
  Button,
  Card,
  Group,
  Menu,
  Stack,
  Switch,
  Text,
  TextInput,
  Title,
  Tooltip,
} from '@mantine/core';
import { notifications } from '@mantine/notifications';
import { IconArrowDown, IconArrowUp, IconCheck, IconDeviceFloppy, IconPlus, IconRocket, IconTrash } from '@tabler/icons-react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../api/client';
import type { FieldProblem, StepDefinition } from '../api/types';
import { workflowsApi } from '../api/workflows';
import { FlowPreview } from '../components/FlowPreview';
import { ProblemAlert } from '../components/ProblemAlert';
import { StatusBadge } from '../components/StatusBadge';
import { StepEditor } from '../components/StepEditor';
import {
  STEP_TYPES,
  appendStep,
  generalProblems,
  moveStep,
  newStep,
  problemsForStep,
  removeStep,
  renameKey,
  stepTypeInfo,
} from '../lib/definition';

export function VersionEditorPage() {
  const { workflowId = '', versionNumber = '1' } = useParams();
  const number = Number(versionNumber);
  const queryClient = useQueryClient();

  const workflow = useQuery({ queryKey: ['workflow', workflowId], queryFn: () => workflowsApi.get(workflowId).then((r) => r.data) });
  const version = useQuery({
    queryKey: ['version', workflowId, number],
    queryFn: () => workflowsApi.version(workflowId, number),
  });

  const [steps, setSteps] = useState<StepDefinition[]>([]);
  const [changeNote, setChangeNote] = useState('');
  const [etag, setEtag] = useState<string | undefined>();
  const [dirty, setDirty] = useState(false);
  const [problems, setProblems] = useState<FieldProblem[] | null>(null);
  const [openSteps, setOpenSteps] = useState<string[]>([]);
  const [activateOnPublish, setActivateOnPublish] = useState(true);

  useEffect(() => {
    if (version.data && !dirty) {
      setSteps(version.data.data.steps);
      setChangeNote(version.data.data.version.changeNote ?? '');
      setEtag(version.data.etag ?? undefined);
    }
  }, [version.data, dirty]);

  // Warn before leaving with unsaved edits.
  useEffect(() => {
    if (!dirty) return;
    const handler = (e: BeforeUnloadEvent) => e.preventDefault();
    window.addEventListener('beforeunload', handler);
    return () => window.removeEventListener('beforeunload', handler);
  }, [dirty]);

  const update = (next: StepDefinition[]) => {
    setSteps(next);
    setDirty(true);
  };

  const save = useMutation({
    mutationFn: () => workflowsApi.saveDefinition(workflowId, number, steps, changeNote || null, etag),
    onSuccess: (result) => {
      setEtag(result.etag ?? undefined);
      setDirty(false);
      queryClient.setQueryData(['version', workflowId, number], result);
      queryClient.invalidateQueries({ queryKey: ['versions', workflowId] });
      notifications.show({ color: 'green', message: 'Draft saved' });
    },
  });

  const validate = useMutation({
    mutationFn: async () => {
      if (dirty) await save.mutateAsync();
      return workflowsApi.validate(workflowId, number);
    },
    onSuccess: (result) => {
      setProblems(result.errors);
      notifications.show(
        result.valid
          ? { color: 'green', message: 'The workflow is valid and ready to publish' }
          : { color: 'orange', message: `${result.errors.length} problem(s) found` },
      );
    },
  });

  const publish = useMutation({
    mutationFn: async () => {
      let tag = etag;
      if (dirty) tag = (await save.mutateAsync()).etag ?? undefined;
      return workflowsApi.publish(workflowId, number, activateOnPublish, tag);
    },
    onSuccess: (result) => {
      setProblems([]);
      queryClient.invalidateQueries({ queryKey: ['version', workflowId, number] });
      queryClient.invalidateQueries({ queryKey: ['versions', workflowId] });
      queryClient.invalidateQueries({ queryKey: ['workflow', workflowId] });
      queryClient.invalidateQueries({ queryKey: ['workflows'] });
      notifications.show({
        color: 'green',
        message: `Version ${result.version.versionNumber} published${activateOnPublish ? ' and activated' : ''}`,
      });
    },
    onError: (error) => {
      if (error instanceof ApiError && error.code === 'invalid-definition') setProblems(error.problem.errors ?? []);
    },
  });

  if (version.isLoading) return <Text>Loading…</Text>;
  if (version.error || !version.data) return <ProblemAlert error={version.error} title="Could not load version" />;

  const summary = version.data.data.version;
  const readOnly = summary.status !== 'DRAFT' || workflow.data?.status === 'ARCHIVED';
  const conflict = save.error instanceof ApiError && save.error.status === 412;
  const allProblems = problems ?? [];

  const addStep = (type: StepDefinition['type']) => {
    const step = newStep(type, steps);
    update(appendStep(steps, step));
    setOpenSteps((open) => [...open, step.key]);
  };

  return (
    <Stack>
      <Group justify="space-between" align="flex-start">
        <div>
          <Anchor component={Link} to={`/workflows/${workflowId}`} size="sm">
            ← {workflow.data?.name ?? 'Workflow'}
          </Anchor>
          <Group gap="sm">
            <Title order={2}>Version {summary.versionNumber}</Title>
            <StatusBadge status={summary.status} />
            {summary.active && <Badge color="green">active</Badge>}
            {dirty && <Badge color="yellow">unsaved changes</Badge>}
          </Group>
        </div>
        {!readOnly && (
          <Group>
            <Button variant="default" leftSection={<IconDeviceFloppy size={16} />} onClick={() => save.mutate()} loading={save.isPending} disabled={!dirty}>
              Save draft
            </Button>
            <Button variant="light" leftSection={<IconCheck size={16} />} onClick={() => validate.mutate()} loading={validate.isPending}>
              Validate
            </Button>
            <Tooltip label="Freezes this version; edits then need a new draft">
              <Button leftSection={<IconRocket size={16} />} onClick={() => publish.mutate()} loading={publish.isPending}>
                Publish
              </Button>
            </Tooltip>
          </Group>
        )}
      </Group>

      {readOnly && (
        <Alert color="blue" variant="light">
          {summary.status === 'DRAFT'
            ? 'This workflow is archived and can no longer be edited.'
            : 'Published versions are read-only. Create a new draft from the workflow page to make changes.'}
        </Alert>
      )}
      {conflict && (
        <Alert color="orange" title="Someone else changed this draft">
          Your copy is out of date.{' '}
          <Anchor
            onClick={() => {
              setDirty(false);
              save.reset();
              version.refetch();
            }}
          >
            Discard my changes and reload
          </Anchor>
        </Alert>
      )}
      {!conflict && <ProblemAlert error={save.error} title="Could not save" />}
      {publish.error && !(publish.error instanceof ApiError && publish.error.code === 'invalid-definition') && (
        <ProblemAlert error={publish.error} title="Could not publish" />
      )}
      {problems && problems.length > 0 && (
        <Alert color="red" title={`${problems.length} problem(s) block publishing`}>
          {generalProblems(problems).map((p) => (
            <Text size="sm" key={p.field + p.message}>
              {p.message}
            </Text>
          ))}
          <Text size="sm">Steps with problems are marked below.</Text>
        </Alert>
      )}
      {problems && problems.length === 0 && validate.isSuccess && !dirty && (
        <Alert color="green" icon={<IconCheck size={16} />}>
          No problems found.
        </Alert>
      )}

      {!readOnly && (
        <Group align="flex-end">
          <TextInput
            label="Change note"
            placeholder="What changed in this version?"
            value={changeNote}
            maxLength={500}
            onChange={(e) => {
              setChangeNote(e.currentTarget.value);
              setDirty(true);
            }}
            flex={1}
          />
          <Switch label="Activate when published" checked={activateOnPublish} onChange={(e) => setActivateOnPublish(e.currentTarget.checked)} mb={8} />
        </Group>
      )}

      {steps.length > 0 && <FlowPreview steps={steps} />}

      <Card withBorder p={0}>
        <Accordion multiple value={openSteps} onChange={setOpenSteps} chevronPosition="left">
          {steps.map((step, index) => {
            const stepProblems = problemsForStep(allProblems, index);
            return (
              <Accordion.Item key={step.key + index} value={step.key}>
                <Group wrap="nowrap" pr="sm">
                  <Accordion.Control>
                    <Group gap="sm">
                      <Text c="dimmed" size="sm" w={20}>
                        {index + 1}
                      </Text>
                      <Badge color={stepTypeInfo(step.type).color} variant="light" w={110}>
                        {step.type}
                      </Badge>
                      <Text fw={500}>{step.name}</Text>
                      <Text size="xs" c="dimmed" ff="monospace">
                        {step.key}
                      </Text>
                      {stepProblems.length > 0 && (
                        <Badge color="red" size="sm">
                          {stepProblems.length} problem{stepProblems.length > 1 ? 's' : ''}
                        </Badge>
                      )}
                    </Group>
                  </Accordion.Control>
                  {!readOnly && (
                    <Group gap={4} wrap="nowrap">
                      <Button size="compact-xs" variant="subtle" aria-label="Move up" disabled={index === 0} onClick={() => update(moveStep(steps, index, -1))}>
                        <IconArrowUp size={14} />
                      </Button>
                      <Button size="compact-xs" variant="subtle" aria-label="Move down" disabled={index === steps.length - 1} onClick={() => update(moveStep(steps, index, 1))}>
                        <IconArrowDown size={14} />
                      </Button>
                      <Button size="compact-xs" variant="subtle" color="red" aria-label="Delete step" onClick={() => update(removeStep(steps, index))}>
                        <IconTrash size={14} />
                      </Button>
                    </Group>
                  )}
                </Group>
                <Accordion.Panel>
                  <StepEditor
                    step={step}
                    index={index}
                    steps={steps}
                    problems={stepProblems}
                    readOnly={readOnly}
                    onChange={(changed) => update(steps.map((s, i) => (i === index ? changed : s)))}
                    onRenameKey={(from, to) => {
                      update(renameKey(steps, from, to));
                      setOpenSteps((open) => open.map((k) => (k === from ? to : k)));
                    }}
                  />
                </Accordion.Panel>
              </Accordion.Item>
            );
          })}
        </Accordion>
        {steps.length === 0 && (
          <Text c="dimmed" ta="center" p="xl">
            No steps yet. The first step you add is where every run starts.
          </Text>
        )}
      </Card>

      {!readOnly && (
        <Menu position="bottom-start">
          <Menu.Target>
            <Button variant="light" leftSection={<IconPlus size={16} />} w="fit-content">
              Add step
            </Button>
          </Menu.Target>
          <Menu.Dropdown>
            {STEP_TYPES.map((t) => (
              <Menu.Item key={t.type} onClick={() => addStep(t.type)}>
                <Text size="sm" fw={500}>
                  {t.label}
                </Text>
                <Text size="xs" c="dimmed">
                  {t.description}
                </Text>
              </Menu.Item>
            ))}
          </Menu.Dropdown>
        </Menu>
      )}
    </Stack>
  );
}
