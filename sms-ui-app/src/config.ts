export interface AppConfig {
  clientId: string;
  authority: string;
  apiScope: string;
  /** Empty in development: the Vite dev server proxies the API paths. Set to the API Management URL in Azure. */
  apiBaseUrl: string;
  claims: { subscription: string; school: string };
}

let current: AppConfig | undefined;

/** Loads public/config.json at start-up, so one build can be promoted from dev to prod. */
export async function loadConfig(): Promise<AppConfig> {
  const response = await fetch('/config.json', { cache: 'no-store' });
  if (!response.ok) {
    throw new Error(`config.json could not be loaded (${response.status})`);
  }
  current = (await response.json()) as AppConfig;
  return current;
}

export function getConfig(): AppConfig {
  if (!current) throw new Error('The configuration has not been loaded yet');
  return current;
}

export function setConfigForTests(config: AppConfig) {
  current = config;
}

/** True while the placeholder values of the template are still in config.json. */
export function isPlaceholder(config: AppConfig): boolean {
  return config.clientId.startsWith('REPLACE') || config.authority.includes('REPLACE');
}
