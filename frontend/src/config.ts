export interface AppConfig {
  authEnabled: boolean;
  oidcAuthority: string;
  oidcClientId: string;
  oidcScope: string;
}

declare global {
  interface Window {
    __APP_CONFIG__?: Partial<AppConfig>;
  }
}

/** Runtime configuration from /config.js, so one image works in every environment. */
export const appConfig: AppConfig = {
  authEnabled: false,
  oidcAuthority: '',
  oidcClientId: '',
  oidcScope: 'openid profile',
  ...(typeof window !== 'undefined' ? window.__APP_CONFIG__ : {}),
};

/** Path prefixes routed by nginx (and the Vite dev proxy) to each service. */
export const WORKFLOW_API = '/workflow-api/api/v1';
export const EXECUTION_API = '/execution-api/api/v1';
