import { useMsal } from '@azure/msal-react';
import { createContext, useCallback, useContext, useMemo, useState, type ReactNode } from 'react';
import { getConfig } from '../config';
import { permissionsOf, pickRole, type Permission, type Role } from './permissions';
import { getSelectedSchool, setSelectedSchool } from './schoolStore';

export interface SmsUser {
  userId: string;
  name: string;
  email: string;
  /** Undefined while the account has no (recognised) SMS role. */
  role: Role | undefined;
  subscriptionId: string | undefined;
  /** Undefined for subscription-wide users and the platform operator. */
  schoolId: string | undefined;
}

export interface AuthState {
  user: SmsUser | undefined;
  hasPermission: (permission: Permission) => boolean;
  hasAnyPermission: (...permissions: readonly Permission[]) => boolean;
  /** Works on all schools of its subscription: shows the school switcher. */
  isSubscriptionWide: boolean;
  /** Chosen school of a subscription admin; "" means all schools. */
  selectedSchoolId: string;
  setSelectedSchoolId: (schoolId: string) => void;
  signIn: () => void;
  signOut: () => void;
}

export const AuthContext = createContext<AuthState | undefined>(undefined);

export function useAuth(): AuthState {
  const value = useContext(AuthContext);
  if (!value) throw new Error('useAuth must be used inside AuthProvider');
  return value;
}

/** Builds the state from a user; shared by the real provider and the tests. */
export function buildAuthState(
  user: SmsUser | undefined,
  actions: Partial<Pick<AuthState, 'signIn' | 'signOut' | 'selectedSchoolId' | 'setSelectedSchoolId'>> = {},
): AuthState {
  const permissions = permissionsOf(user?.role);
  return {
    user,
    hasPermission: (permission) => permissions.includes(permission),
    hasAnyPermission: (...wanted) => wanted.some((permission) => permissions.includes(permission)),
    isSubscriptionWide: user?.role === 'SUBSCRIPTION_ADMIN',
    selectedSchoolId: actions.selectedSchoolId ?? '',
    setSelectedSchoolId: actions.setSelectedSchoolId ?? (() => undefined),
    signIn: actions.signIn ?? (() => undefined),
    signOut: actions.signOut ?? (() => undefined),
  };
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const { instance, accounts } = useMsal();
  const [selectedSchoolId, setSelected] = useState(getSelectedSchool());

  const account = accounts[0];
  const user = useMemo<SmsUser | undefined>(() => {
    if (!account) return undefined;
    const claims = (account.idTokenClaims ?? {}) as Record<string, unknown>;
    const { claims: names } = getConfig();
    const text = (key: string) => (typeof claims[key] === 'string' ? (claims[key] as string) : undefined);
    return {
      userId: text('oid') ?? account.localAccountId,
      name: text('name') ?? account.name ?? '',
      email: (text('email') ?? text('preferred_username') ?? account.username ?? '').toLowerCase(),
      role: pickRole(claims['roles']),
      subscriptionId: text(names.subscription),
      schoolId: text(names.school),
    };
  }, [account]);

  const setSelectedSchoolId = useCallback((schoolId: string) => {
    setSelectedSchool(schoolId);
    setSelected(schoolId);
  }, []);

  const value = useMemo(
    () =>
      buildAuthState(user, {
        selectedSchoolId,
        setSelectedSchoolId,
        signIn: () => void instance.loginRedirect({ scopes: [getConfig().apiScope] }),
        signOut: () => {
          setSelectedSchool('');
          void instance.logoutRedirect();
        },
      }),
    [user, selectedSchoolId, setSelectedSchoolId, instance],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
