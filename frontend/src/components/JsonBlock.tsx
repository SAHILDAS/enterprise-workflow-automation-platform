import { Code } from '@mantine/core';
import type { Json } from '../api/types';

export function JsonBlock({ value, maxHeight = 240 }: { value: Json | undefined; maxHeight?: number }) {
  if (value === undefined || value === null) {
    return (
      <Code c="dimmed" fz="xs">
        –
      </Code>
    );
  }
  return (
    <Code block fz="xs" style={{ maxHeight, overflow: 'auto' }}>
      {JSON.stringify(value, null, 2)}
    </Code>
  );
}
