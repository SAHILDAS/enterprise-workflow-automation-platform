import { EXECUTION_API } from '../config';
import { request } from './client';
import type { Approval, Execution, ExecutionDetail, ExecutionStatus, JsonObject, Page, TimelineEntry } from './types';

export interface ExecutionQuery {
  workflowId?: string;
  status?: ExecutionStatus | '';
  page?: number;
  size?: number;
}

export const executionsApi = {
  list: (query: ExecutionQuery) =>
    request<Page<Execution>>(`${EXECUTION_API}/executions`, { query: { ...query } }).then((r) => r.data),

  get: (id: string) => request<ExecutionDetail>(`${EXECUTION_API}/executions/${id}`).then((r) => r.data),

  timeline: (id: string) =>
    request<TimelineEntry[]>(`${EXECUTION_API}/executions/${id}/timeline`).then((r) => r.data),

  /** A fresh idempotency key per user action makes double-clicks and network retries safe. */
  start: (workflowId: string, input: JsonObject, idempotencyKey: string, version?: number) =>
    request<Execution>(`${EXECUTION_API}/executions`, {
      method: 'POST',
      body: { workflowId, input, version },
      idempotencyKey,
    }).then((r) => r.data),

  cancel: (id: string, comment?: string) =>
    request<Execution>(`${EXECUTION_API}/executions/${id}/cancel`, { method: 'POST', body: { comment } }).then((r) => r.data),

  retry: (id: string) =>
    request<Execution>(`${EXECUTION_API}/executions/${id}/retry`, { method: 'POST' }).then((r) => r.data),

  decide: (id: string, stepKey: string, decision: 'approve' | 'reject', comment?: string) =>
    request<Execution>(`${EXECUTION_API}/executions/${id}/steps/${encodeURIComponent(stepKey)}/${decision}`, {
      method: 'POST',
      body: { comment },
    }).then((r) => r.data),

  approvals: (query: { assignee?: string; page?: number; size?: number }) =>
    request<Page<Approval>>(`${EXECUTION_API}/approvals`, { query }).then((r) => r.data),
};

export const ACTIVE_STATUSES: ExecutionStatus[] = ['PENDING', 'RUNNING', 'WAITING'];
