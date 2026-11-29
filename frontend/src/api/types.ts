// Mirrors the services' DTOs (see Swagger UI at /swagger-ui on each service).

export type StepType = 'HTTP' | 'DELAY' | 'APPROVAL' | 'NOTIFICATION' | 'CONDITION';
export type WorkflowStatus = 'DRAFT' | 'ACTIVE' | 'INACTIVE' | 'ARCHIVED';
export type VersionStatus = 'DRAFT' | 'PUBLISHED' | 'DEPRECATED';
export type ExecutionStatus = 'PENDING' | 'RUNNING' | 'WAITING' | 'COMPLETED' | 'FAILED' | 'CANCELLED' | 'TIMED_OUT';
export type StepExecutionStatus =
  | 'SCHEDULED'
  | 'RUNNING'
  | 'WAITING'
  | 'WAITING_APPROVAL'
  | 'RETRY_SCHEDULED'
  | 'COMPLETED'
  | 'FAILED'
  | 'SKIPPED'
  | 'CANCELLED';

export type Json = null | boolean | number | string | Json[] | { [key: string]: Json };
export type JsonObject = { [key: string]: Json };

export interface Page<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface FieldProblem {
  field: string;
  message: string;
}

export interface Problem {
  type?: string;
  title?: string;
  status: number;
  detail?: string;
  code?: string;
  requestId?: string;
  traceId?: string;
  errors?: FieldProblem[];
}

export interface Workflow {
  id: string;
  name: string;
  description: string | null;
  status: WorkflowStatus;
  activeVersionNumber: number | null;
  stats: { runCount: number; failureCount: number; lastRunAt: string | null; lastRunStatus: string | null };
  createdAt: string;
  createdBy: string | null;
  updatedAt: string;
  updatedBy: string | null;
  version: number;
}

export interface RetryPolicy {
  maxAttempts?: number | null;
  initialDelayMs?: number | null;
  multiplier?: number | null;
  maxDelayMs?: number | null;
}

export interface Branch {
  when: string;
  next: string;
}

export interface StepDefinition {
  key: string;
  name: string;
  type: StepType;
  config: JsonObject | null;
  retryPolicy: RetryPolicy | null;
  timeoutSeconds: number | null;
  next: string | null;
  branches: Branch[];
}

export interface VersionSummary {
  id: string;
  workflowId: string;
  versionNumber: number;
  status: VersionStatus;
  active: boolean;
  changeNote: string | null;
  stepCount: number;
  createdAt: string;
  createdBy: string | null;
  updatedAt: string;
  publishedAt: string | null;
  publishedBy: string | null;
  lockVersion: number;
}

export interface VersionDetail {
  version: VersionSummary;
  steps: StepDefinition[];
}

export interface ValidationResult {
  valid: boolean;
  errors: FieldProblem[];
}

export interface Execution {
  id: string;
  workflowId: string;
  workflowName: string | null;
  versionNumber: number | null;
  status: ExecutionStatus;
  currentStepKey: string | null;
  initiatedBy: string | null;
  trigger: string;
  input: Json;
  output: Json;
  errorMessage: string | null;
  createdAt: string;
  startedAt: string | null;
  completedAt: string | null;
  deadlineAt: string | null;
  legacy: boolean;
  version: number;
}

export interface StepExecution {
  id: string;
  stepKey: string | null;
  stepName: string;
  stepType: string;
  sequence: number;
  status: StepExecutionStatus;
  attempt: number;
  createdAt: string;
  startedAt: string | null;
  completedAt: string | null;
  nextRunAt: string | null;
  output: Json;
  errorMessage: string | null;
  approval: {
    assignees: string[];
    decision: string | null;
    decidedBy: string | null;
    comment: string | null;
    decidedAt: string | null;
    expiresAt: string | null;
  } | null;
}

export interface ExecutionDetail {
  execution: Execution;
  steps: StepExecution[];
}

export interface TimelineEntry {
  id: string;
  stepKey: string | null;
  type: string;
  message: string | null;
  details: Json;
  actor: string | null;
  occurredAt: string;
}

export interface Approval {
  executionId: string;
  workflowId: string;
  workflowName: string | null;
  versionNumber: number | null;
  stepKey: string;
  stepName: string;
  assignees: string[];
  instructions: string | null;
  initiatedBy: string | null;
  requestedAt: string;
  expiresAt: string | null;
}
