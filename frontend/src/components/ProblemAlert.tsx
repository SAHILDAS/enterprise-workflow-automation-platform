import { Alert, List, Text } from '@mantine/core';
import { IconAlertCircle } from '@tabler/icons-react';
import { ApiError, describeError } from '../api/client';

export function ProblemAlert({ error, title }: { error: unknown; title?: string }) {
  if (!error) return null;
  const fieldErrors = error instanceof ApiError ? (error.problem.errors ?? []) : [];
  return (
    <Alert color="red" icon={<IconAlertCircle size={18} />} title={title ?? 'Request failed'} role="alert">
      <Text size="sm">{describeError(error)}</Text>
      {fieldErrors.length > 0 && (
        <List size="sm" mt="xs">
          {fieldErrors.map((e) => (
            <List.Item key={`${e.field}:${e.message}`}>
              <Text span ff="monospace" size="xs">
                {e.field}
              </Text>{' '}
              {e.message}
            </List.Item>
          ))}
        </List>
      )}
    </Alert>
  );
}
