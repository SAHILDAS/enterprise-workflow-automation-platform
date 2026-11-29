import {
  ActionIcon,
  Alert,
  Badge,
  Button,
  Divider,
  Group,
  JsonInput,
  NumberInput,
  Select,
  SimpleGrid,
  Stack,
  TagsInput,
  Text,
  TextInput,
  Textarea,
} from '@mantine/core';
import { IconPlus, IconTrash } from '@tabler/icons-react';
import { useState } from 'react';
import type { FieldProblem, Json, JsonObject, RetryPolicy, StepDefinition } from '../api/types';
import { isValidKey, stepTypeInfo } from '../lib/definition';

interface StepEditorProps {
  step: StepDefinition;
  index: number;
  steps: StepDefinition[];
  problems: FieldProblem[];
  readOnly?: boolean;
  onChange: (step: StepDefinition) => void;
  onRenameKey: (from: string, to: string) => void;
}

const END = '__end__';

/** Form for one step. Field errors come from the server's validate/publish response. */
export function StepEditor({ step, index, steps, problems, readOnly, onChange, onRenameKey }: StepEditorProps) {
  const [keyDraft, setKeyDraft] = useState(step.key);
  const [prevKey, setPrevKey] = useState(step.key);
  if (prevKey !== step.key) {
    setPrevKey(step.key);
    setKeyDraft(step.key);
  }
  const error = (field: string) =>
    problems.filter((p) => p.field === field).map((p) => p.message).join('; ') || undefined;
  const config: JsonObject = step.config ?? {};
  const setConfig = (patch: JsonObject) => onChange({ ...step, config: { ...config, ...patch } });
  const text = (name: string) => (typeof config[name] === 'string' ? (config[name] as string) : '');

  const targets = [
    { value: END, label: 'End the run' },
    ...steps.filter((s) => s.key !== step.key).map((s) => ({ value: s.key, label: `${s.name} (${s.key})` })),
  ];
  const keyError = !isValidKey(keyDraft)
    ? 'Lowercase letters, digits, _ or -; must start with a letter'
    : keyDraft !== step.key && steps.some((s) => s.key === keyDraft)
      ? 'Another step already uses this key'
      : error('key');
  const stepLevelProblems = problems.filter((p) => p.field === '');

  return (
    <Stack gap="sm">
      <Group gap="xs">
        <Badge color={stepTypeInfo(step.type).color}>{stepTypeInfo(step.type).label}</Badge>
        {index === 0 && <Badge variant="outline">Entry point</Badge>}
      </Group>
      {stepLevelProblems.map((p) => (
        <Alert key={p.message} color="red" variant="light" p="xs">
          {p.message}
        </Alert>
      ))}
      <SimpleGrid cols={{ base: 1, sm: 2 }}>
        <TextInput
          label="Name"
          value={step.name}
          disabled={readOnly}
          error={error('name')}
          onChange={(e) => onChange({ ...step, name: e.currentTarget.value })}
        />
        <TextInput
          label="Key"
          description="Referenced by other steps and templates"
          value={keyDraft}
          disabled={readOnly}
          error={keyError}
          onChange={(e) => setKeyDraft(e.currentTarget.value)}
          onBlur={() => {
            if (keyDraft !== step.key && isValidKey(keyDraft) && !steps.some((s) => s.key === keyDraft)) {
              onRenameKey(step.key, keyDraft);
            }
          }}
        />
      </SimpleGrid>

      {step.type === 'HTTP' && (
        <>
          <Group grow align="flex-start">
            <Select
              label="Method"
              data={['GET', 'POST', 'PUT', 'PATCH', 'DELETE']}
              value={text('method') || 'GET'}
              disabled={readOnly}
              error={error('config.method')}
              onChange={(v) => setConfig({ method: v ?? 'GET' })}
              allowDeselect={false}
              maw={140}
            />
            <TextInput
              label="URL"
              placeholder="https://api.example.com/orders/{{input.orderId}}"
              value={text('url')}
              disabled={readOnly}
              error={error('config.url')}
              onChange={(e) => setConfig({ url: e.currentTarget.value })}
            />
          </Group>
          <JsonField
            label="Headers"
            description='e.g. {"Authorization": "Bearer …"}'
            value={config.headers}
            readOnly={readOnly}
            error={error('config.headers')}
            onChange={(headers) => setConfig({ headers })}
          />
          <JsonField
            label="Body"
            description="JSON sent as the request body; templates allowed"
            value={config.body}
            readOnly={readOnly}
            error={error('config.body')}
            onChange={(body) => setConfig({ body })}
          />
          <TextInput
            label="Success statuses"
            description="Comma-separated; empty means any 2xx"
            value={Array.isArray(config.successStatuses) ? (config.successStatuses as number[]).join(', ') : ''}
            disabled={readOnly}
            error={error('config.successStatuses')}
            onChange={(e) => {
              const values = e.currentTarget.value
                .split(',')
                .map((v) => Number(v.trim()))
                .filter((v) => Number.isInteger(v) && v > 0);
              setConfig({ successStatuses: values.length ? values : null });
            }}
          />
        </>
      )}

      {step.type === 'DELAY' && (
        <TextInput
          label="Duration"
          description="ISO-8601: PT30S, PT10M, PT2H, P1D (max 30 days)"
          value={text('duration')}
          disabled={readOnly}
          error={error('config.duration')}
          onChange={(e) => setConfig({ duration: e.currentTarget.value })}
        />
      )}

      {step.type === 'APPROVAL' && (
        <>
          <TagsInput
            label="Assignees"
            description="User names allowed to decide; leave empty to let anyone with approval rights decide"
            value={Array.isArray(config.assignees) ? (config.assignees as string[]) : []}
            disabled={readOnly}
            error={error('config.assignees')}
            onChange={(assignees) => setConfig({ assignees })}
          />
          <Textarea
            label="Instructions"
            autosize
            minRows={2}
            value={text('instructions')}
            disabled={readOnly}
            error={error('config.instructions')}
            onChange={(e) => setConfig({ instructions: e.currentTarget.value })}
          />
          <SimpleGrid cols={{ base: 1, sm: 3 }}>
            <TextInput
              label="Expires after"
              placeholder="P2D"
              value={text('expiresAfter')}
              disabled={readOnly}
              error={error('config.expiresAfter')}
              onChange={(e) => setConfig({ expiresAfter: e.currentTarget.value || null })}
            />
            <Select
              label="On expiry"
              data={['REJECT', 'APPROVE']}
              value={text('onExpiry') || 'REJECT'}
              disabled={readOnly}
              allowDeselect={false}
              onChange={(v) => setConfig({ onExpiry: v })}
            />
            <Select
              label="When rejected"
              data={[
                { value: 'FAIL', label: 'Fail the run' },
                { value: 'CONTINUE', label: 'Continue' },
              ]}
              value={text('rejectAction') || 'FAIL'}
              disabled={readOnly}
              allowDeselect={false}
              onChange={(v) => setConfig({ rejectAction: v })}
            />
          </SimpleGrid>
        </>
      )}

      {step.type === 'NOTIFICATION' && (
        <>
          <Select
            label="Channel"
            data={[
              { value: 'LOG', label: 'Service log' },
              { value: 'WEBHOOK', label: 'Webhook (POST JSON)' },
            ]}
            value={text('channel') || 'LOG'}
            disabled={readOnly}
            allowDeselect={false}
            onChange={(v) => setConfig({ channel: v })}
          />
          <Textarea
            label="Message"
            description="Templates allowed, e.g. Order {{input.orderId}} approved"
            autosize
            minRows={2}
            value={text('message')}
            disabled={readOnly}
            error={error('config.message')}
            onChange={(e) => setConfig({ message: e.currentTarget.value })}
          />
          {text('channel') === 'WEBHOOK' && (
            <TextInput
              label="Webhook URL"
              value={text('url')}
              disabled={readOnly}
              error={error('config.url')}
              onChange={(e) => setConfig({ url: e.currentTarget.value })}
            />
          )}
        </>
      )}

      {step.type === 'CONDITION' && (
        <Stack gap="xs">
          <Text size="sm" fw={500}>
            Branches (first match wins)
          </Text>
          {error('branches') && (
            <Text size="xs" c="red">
              {error('branches')}
            </Text>
          )}
          {step.branches.map((branch, b) => (
            <Group key={b} align="flex-start" wrap="nowrap">
              <TextInput
                flex={1}
                placeholder="input.amount > 1000 and steps.check.output.status == 200"
                aria-label={`Branch ${b + 1} condition`}
                value={branch.when}
                disabled={readOnly}
                error={error(`branches[${b}].when`)}
                onChange={(e) => {
                  const branches = [...step.branches];
                  branches[b] = { ...branch, when: e.currentTarget.value };
                  onChange({ ...step, branches });
                }}
              />
              <Select
                w={220}
                aria-label={`Branch ${b + 1} target`}
                placeholder="Go to…"
                data={targets.filter((t) => t.value !== END)}
                value={branch.next || null}
                disabled={readOnly}
                error={error(`branches[${b}].next`)}
                onChange={(v) => {
                  const branches = [...step.branches];
                  branches[b] = { ...branch, next: v ?? '' };
                  onChange({ ...step, branches });
                }}
              />
              {!readOnly && (
                <ActionIcon
                  variant="subtle"
                  color="red"
                  mt={4}
                  aria-label={`Remove branch ${b + 1}`}
                  onClick={() => onChange({ ...step, branches: step.branches.filter((_, i) => i !== b) })}
                >
                  <IconTrash size={16} />
                </ActionIcon>
              )}
            </Group>
          ))}
          {!readOnly && (
            <Button
              variant="subtle"
              size="xs"
              leftSection={<IconPlus size={14} />}
              onClick={() => onChange({ ...step, branches: [...step.branches, { when: '', next: '' }] })}
              w="fit-content"
            >
              Add branch
            </Button>
          )}
        </Stack>
      )}

      <Select
        label={step.type === 'CONDITION' ? 'Otherwise go to' : 'Then go to'}
        data={targets}
        value={step.next ?? END}
        disabled={readOnly}
        error={error('next')}
        allowDeselect={false}
        onChange={(v) => onChange({ ...step, next: v === END || !v ? null : v })}
      />

      {(step.type === 'HTTP' || step.type === 'NOTIFICATION') && (
        <>
          <Divider label="Reliability" labelPosition="left" />
          <SimpleGrid cols={{ base: 2, sm: 4 }}>
            <NumberInput
              label="Timeout (s)"
              placeholder="30"
              min={1}
              max={300}
              value={step.timeoutSeconds ?? ''}
              disabled={readOnly}
              error={error('timeoutSeconds')}
              onChange={(v) => onChange({ ...step, timeoutSeconds: typeof v === 'number' ? v : null })}
            />
            <RetryField label="Max attempts" placeholder="3" field="maxAttempts" step={step} readOnly={readOnly} error={error} onChange={onChange} />
            <RetryField label="First retry after (ms)" placeholder="1000" field="initialDelayMs" step={step} readOnly={readOnly} error={error} onChange={onChange} />
            <RetryField label="Backoff multiplier" placeholder="2" field="multiplier" step={step} readOnly={readOnly} error={error} onChange={onChange} decimal />
          </SimpleGrid>
        </>
      )}
    </Stack>
  );
}

function RetryField({
  label,
  placeholder,
  field,
  step,
  readOnly,
  error,
  onChange,
  decimal,
}: {
  label: string;
  placeholder: string;
  field: keyof RetryPolicy;
  step: StepDefinition;
  readOnly?: boolean;
  error: (field: string) => string | undefined;
  onChange: (step: StepDefinition) => void;
  decimal?: boolean;
}) {
  return (
    <NumberInput
      label={label}
      placeholder={placeholder}
      min={decimal ? 1 : 0}
      decimalScale={decimal ? 2 : 0}
      value={step.retryPolicy?.[field] ?? ''}
      disabled={readOnly}
      error={error(`retryPolicy.${field}`)}
      onChange={(v) => {
        const retryPolicy = { ...(step.retryPolicy ?? {}), [field]: typeof v === 'number' ? v : null };
        const empty = Object.values(retryPolicy).every((value) => value === null || value === undefined);
        onChange({ ...step, retryPolicy: empty ? null : retryPolicy });
      }}
    />
  );
}

function JsonField({
  label,
  description,
  value,
  readOnly,
  error,
  onChange,
}: {
  label: string;
  description: string;
  value: Json | undefined;
  readOnly?: boolean;
  error?: string;
  onChange: (value: Json) => void;
}) {
  const [text, setText] = useState(() => (value === undefined || value === null ? '' : JSON.stringify(value, null, 2)));
  const [parseError, setParseError] = useState<string | undefined>();
  return (
    <JsonInput
      label={label}
      description={description}
      autosize
      minRows={2}
      maxRows={10}
      value={text}
      disabled={readOnly}
      error={parseError ?? error}
      onChange={(next) => {
        setText(next);
        if (next.trim() === '') {
          setParseError(undefined);
          onChange(null);
          return;
        }
        try {
          onChange(JSON.parse(next) as Json);
          setParseError(undefined);
        } catch {
          setParseError('Not valid JSON yet');
        }
      }}
    />
  );
}
