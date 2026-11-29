import { WORKFLOW_API } from '../config';
import { request } from './client';
import type {
  Page,
  StepDefinition,
  ValidationResult,
  VersionDetail,
  VersionSummary,
  Workflow,
  WorkflowStatus,
} from './types';

export interface WorkflowQuery {
  q?: string;
  status?: WorkflowStatus | '';
  page?: number;
  size?: number;
}

export const workflowsApi = {
  list: (query: WorkflowQuery) =>
    request<Page<Workflow>>(`${WORKFLOW_API}/workflows`, { query: { ...query } }).then((r) => r.data),

  get: (id: string) => request<Workflow>(`${WORKFLOW_API}/workflows/${id}`),

  create: (body: { name: string; description?: string }) =>
    request<Workflow>(`${WORKFLOW_API}/workflows`, { method: 'POST', body }).then((r) => r.data),

  update: (id: string, body: { name: string; description?: string | null }, ifMatch?: string) =>
    request<Workflow>(`${WORKFLOW_API}/workflows/${id}`, { method: 'PUT', body, ifMatch }).then((r) => r.data),

  activate: (id: string, version?: number) =>
    request<Workflow>(`${WORKFLOW_API}/workflows/${id}/activate`, { method: 'POST', query: { version } }).then((r) => r.data),

  deactivate: (id: string) =>
    request<Workflow>(`${WORKFLOW_API}/workflows/${id}/deactivate`, { method: 'POST' }).then((r) => r.data),

  archive: (id: string) =>
    request<Workflow>(`${WORKFLOW_API}/workflows/${id}/archive`, { method: 'POST' }).then((r) => r.data),

  versions: (id: string) =>
    request<VersionSummary[]>(`${WORKFLOW_API}/workflows/${id}/versions`).then((r) => r.data),

  version: (id: string, versionNumber: number) =>
    request<VersionDetail>(`${WORKFLOW_API}/workflows/${id}/versions/${versionNumber}`),

  createDraft: (id: string, cloneFrom?: number) =>
    request<VersionDetail>(`${WORKFLOW_API}/workflows/${id}/versions`, {
      method: 'POST',
      body: cloneFrom ? { cloneFrom } : {},
    }).then((r) => r.data),

  saveDefinition: (id: string, versionNumber: number, steps: StepDefinition[], changeNote: string | null, ifMatch?: string) =>
    request<VersionDetail>(`${WORKFLOW_API}/workflows/${id}/versions/${versionNumber}/definition`, {
      method: 'PUT',
      body: { steps, changeNote },
      ifMatch,
    }),

  validate: (id: string, versionNumber: number) =>
    request<ValidationResult>(`${WORKFLOW_API}/workflows/${id}/versions/${versionNumber}/validate`, {
      method: 'POST',
    }).then((r) => r.data),

  publish: (id: string, versionNumber: number, activate: boolean, ifMatch?: string) =>
    request<VersionDetail>(`${WORKFLOW_API}/workflows/${id}/versions/${versionNumber}/publish`, {
      method: 'POST',
      body: { activate },
      ifMatch,
    }).then((r) => r.data),
};
