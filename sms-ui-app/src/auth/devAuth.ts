import type { SmsUser } from './AuthContext';
import { ROLES, type Role } from './permissions';

/**
 * Development only: while sign-in (Entra) is not set up, VITE_DEV_ROLE in .env.development makes the UI
 * behave as a signed-in user with that role. `import.meta.env.DEV` is false in a production build, so
 * this can never be active in Azure.
 */
export function devUser(): SmsUser | undefined {
  if (!import.meta.env.DEV) return undefined;
  const role = import.meta.env.VITE_DEV_ROLE as Role | undefined;
  if (!role || !ROLES.includes(role)) return undefined;
  return {
    userId: 'dev-user',
    name: `Dev ${role}`,
    email: 'dev@localhost',
    role,
    subscriptionId: 'dev-subscription',
    schoolId: role === 'SUBSCRIPTION_ADMIN' || role === 'SUPER_ADMIN' ? undefined : 'dev-school',
  };
}
