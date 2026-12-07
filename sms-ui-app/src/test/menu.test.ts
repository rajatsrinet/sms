import { describe, expect, it } from 'vitest';
import { buildAuthState } from '../auth/AuthContext';
import type { Role } from '../auth/permissions';
import { visibleMenu } from '../menu';

function labelsFor(role: Role | undefined): string[] {
  const auth = buildAuthState(
    role && { userId: 'u', name: 'U', email: 'u@x.com', role, subscriptionId: 's', schoolId: 'c' },
  );
  return visibleMenu(Boolean(role), auth.hasAnyPermission).flatMap((group) => group.items.map((item) => item.label));
}

// Section 3.4 of the architecture document.
describe('menu per role', () => {
  it('signed out sees only Contact Us', () => {
    expect(labelsFor(undefined)).toEqual(['Contact Us']);
  });

  it('student', () => {
    expect(labelsFor('STUDENT')).toEqual(['Home', 'My Profile', 'Contact Us']);
  });

  it('teacher', () => {
    expect(labelsFor('TEACHER')).toEqual(['Home', 'Show Students', 'My Profile', 'Contact Us']);
  });

  it.each(['ADMIN', 'PRINCIPAL'] as Role[])('%s', (role) => {
    expect(labelsFor(role)).toEqual([
      'Home',
      'Student Registration',
      'Staff Registration',
      'Show Students',
      'Show Staff',
      'My Profile',
      'Contact Us',
    ]);
  });

  it('subscription admin cannot register students', () => {
    expect(labelsFor('SUBSCRIPTION_ADMIN')).toEqual([
      'Home',
      'Staff Registration',
      'Show Students',
      'Show Staff',
      'My Profile',
      'Contact Us',
    ]);
  });

  it('super admin sees no school pages', () => {
    expect(labelsFor('SUPER_ADMIN')).toEqual(['Home', 'My Profile', 'Contact Us']);
  });

  it('drops a dropdown whose items are all hidden', () => {
    const auth = buildAuthState({ userId: 'u', name: 'U', email: 'u@x.com', role: 'STUDENT', subscriptionId: 's', schoolId: 'c' });
    const groups = visibleMenu(true, auth.hasAnyPermission);
    expect(groups.some((group) => group.label === 'Registration')).toBe(false);
    expect(groups.some((group) => group.label === 'Show Details')).toBe(false);
  });
});
