import { AppShell, Burger, Button, Group, NavLink, Text } from '@mantine/core';
import { useDisclosure } from '@mantine/hooks';
import { IconChecklist, IconHierarchy2, IconLogout, IconPlayerPlay } from '@tabler/icons-react';
import { Link, Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { useAuth } from './auth/AuthProvider';
import { ApprovalsPage } from './pages/ApprovalsPage';
import { ExecutionDetailPage } from './pages/ExecutionDetailPage';
import { ExecutionsPage } from './pages/ExecutionsPage';
import { VersionEditorPage } from './pages/VersionEditorPage';
import { WorkflowDetailPage } from './pages/WorkflowDetailPage';
import { WorkflowsPage } from './pages/WorkflowsPage';

const NAV = [
  { to: '/workflows', label: 'Workflows', icon: IconHierarchy2 },
  { to: '/executions', label: 'Runs', icon: IconPlayerPlay },
  { to: '/approvals', label: 'Approvals', icon: IconChecklist },
];

export function App() {
  const [opened, { toggle, close }] = useDisclosure();
  const location = useLocation();
  const auth = useAuth();

  if (!auth.ready) {
    return (
      <Text p="xl" c="dimmed">
        Signing in…
      </Text>
    );
  }

  return (
    <AppShell header={{ height: 56 }} navbar={{ width: 220, breakpoint: 'sm', collapsed: { mobile: !opened } }} padding="lg">
      <AppShell.Header>
        <Group h="100%" px="md" justify="space-between">
          <Group>
            <Burger opened={opened} onClick={toggle} hiddenFrom="sm" size="sm" aria-label="Toggle navigation" />
            <Text fw={700}>Workflow Platform</Text>
          </Group>
          <Group gap="sm">
            <Text size="sm" c="dimmed">
              {auth.username}
            </Text>
            {auth.enabled && (
              <Button size="xs" variant="subtle" leftSection={<IconLogout size={14} />} onClick={() => auth.signOut()}>
                Sign out
              </Button>
            )}
          </Group>
        </Group>
      </AppShell.Header>
      <AppShell.Navbar p="xs">
        {NAV.map((item) => (
          <NavLink
            key={item.to}
            component={Link}
            to={item.to}
            label={item.label}
            leftSection={<item.icon size={18} />}
            active={location.pathname.startsWith(item.to)}
            onClick={close}
          />
        ))}
      </AppShell.Navbar>
      <AppShell.Main>
        <Routes>
          <Route path="/" element={<Navigate to="/workflows" replace />} />
          {/* With sign-in enabled, AuthProvider finishes the callback and navigates back to the original page. */}
          <Route path="/auth/callback" element={auth.enabled ? null : <Navigate to="/workflows" replace />} />
          <Route path="/workflows" element={<WorkflowsPage />} />
          <Route path="/workflows/:workflowId" element={<WorkflowDetailPage />} />
          <Route path="/workflows/:workflowId/versions/:versionNumber" element={<VersionEditorPage />} />
          <Route path="/executions" element={<ExecutionsPage />} />
          <Route path="/executions/:executionId" element={<ExecutionDetailPage />} />
          <Route path="/approvals" element={<ApprovalsPage />} />
          <Route path="*" element={<Text>Page not found.</Text>} />
        </Routes>
      </AppShell.Main>
    </AppShell>
  );
}
