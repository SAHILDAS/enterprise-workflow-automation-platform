import { Badge } from '@mantine/core';

const COLORS: Record<string, string> = {
  DRAFT: 'gray',
  ACTIVE: 'green',
  INACTIVE: 'yellow',
  ARCHIVED: 'dark',
  PUBLISHED: 'green',
  DEPRECATED: 'gray',
  PENDING: 'gray',
  SCHEDULED: 'gray',
  RUNNING: 'blue',
  WAITING: 'violet',
  WAITING_APPROVAL: 'grape',
  RETRY_SCHEDULED: 'orange',
  COMPLETED: 'green',
  FAILED: 'red',
  CANCELLED: 'dark',
  TIMED_OUT: 'red',
  SKIPPED: 'gray',
};

export function StatusBadge({ status }: { status: string | null | undefined }) {
  if (!status) return null;
  return (
    <Badge color={COLORS[status] ?? 'gray'} variant="light" radius="sm" style={{ flexShrink: 0, overflow: 'visible' }}>
      {status.replace(/_/g, ' ').toLowerCase()}
    </Badge>
  );
}
