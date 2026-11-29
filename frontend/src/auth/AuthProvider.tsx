import { UserManager, WebStorageStateStore, type User } from 'oidc-client-ts';
import { createContext, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { useNavigate } from 'react-router-dom';
import { setTokenProvider } from '../api/client';
import { appConfig } from '../config';

interface AuthState {
  enabled: boolean;
  user: User | null;
  username: string;
  ready: boolean;
  signIn: () => Promise<void>;
  signOut: () => Promise<void>;
}

const AuthContext = createContext<AuthState | null>(null);

function createManager(): UserManager | null {
  if (!appConfig.authEnabled) return null;
  return new UserManager({
    authority: appConfig.oidcAuthority,
    client_id: appConfig.oidcClientId,
    redirect_uri: `${window.location.origin}/auth/callback`,
    post_logout_redirect_uri: window.location.origin,
    response_type: 'code',
    scope: appConfig.oidcScope,
    automaticSilentRenew: true,
    // Tokens live in sessionStorage: gone when the tab closes, never in a cookie the API reads.
    userStore: new WebStorageStateStore({ store: window.sessionStorage }),
  });
}

/**
 * OIDC Authorization Code + PKCE sign-in when the deployment enables it; otherwise a no-op
 * that reports an anonymous user (matching services running with SECURITY_ENABLED=false).
 */
export function AuthProvider({ children }: { children: ReactNode }) {
  const manager = useMemo(createManager, []);
  const [user, setUser] = useState<User | null>(null);
  const [ready, setReady] = useState(!manager);
  const navigate = useNavigate();

  useEffect(() => {
    if (!manager) return;
    setTokenProvider(async () => (await manager.getUser())?.access_token ?? null);

    const init = async () => {
      if (window.location.pathname === '/auth/callback') {
        const signedIn = await manager.signinRedirectCallback();
        const target = (signedIn.state as string | undefined) ?? '/';
        navigate(target, { replace: true });
        setUser(signedIn);
      } else {
        const existing = await manager.getUser();
        if (!existing || existing.expired) {
          await manager.signinRedirect({ state: window.location.pathname + window.location.search });
          return;
        }
        setUser(existing);
      }
      setReady(true);
    };
    init().catch((error) => {
      console.error('Sign-in failed', error);
      setReady(true);
    });

    const onLoaded = (loaded: User) => setUser(loaded);
    manager.events.addUserLoaded(onLoaded);
    return () => manager.events.removeUserLoaded(onLoaded);
  }, [manager, navigate]);

  const value = useMemo<AuthState>(
    () => ({
      enabled: !!manager,
      user,
      ready,
      username: (user?.profile.preferred_username as string | undefined) ?? user?.profile.sub ?? 'anonymous',
      signIn: async () => manager?.signinRedirect({ state: window.location.pathname }),
      signOut: async () => manager?.signoutRedirect(),
    }),
    [manager, user, ready],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const context = useContext(AuthContext);
  if (!context) throw new Error('useAuth must be used inside AuthProvider');
  return context;
}
