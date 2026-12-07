import { describe, expect, it } from 'vitest';
import { P, ROLE_PERMISSIONS, pickRole, permissionsOf, type Permission, type Role } from '../auth/permissions';

// The matrix of section 3.3 of the architecture document. common-service has the same table in
// RolePermissionsTest; if one changes, the other must change with it.
const MATRIX: Record<Role, Permission[]> = {
  SUPER_ADMIN: ['VIEW_OWN_PROFILE'],
  SUBSCRIPTION_ADMIN: ['REGISTER_ADMIN', 'VIEW_STAFF', 'VIEW_STUDENTS', 'VIEW_OWN_PROFILE'],
  ADMIN: [
    'REGISTER_ADMIN',
    'REGISTER_PRINCIPAL',
    'REGISTER_TEACHER',
    'REGISTER_STUDENT',
    'VIEW_STAFF',
    'VIEW_STUDENTS',
    'VIEW_OWN_PROFILE',
  ],
  PRINCIPAL: ['REGISTER_TEACHER', 'REGISTER_STUDENT', 'VIEW_STAFF', 'VIEW_STUDENTS', 'VIEW_OWN_PROFILE'],
  TEACHER: ['VIEW_STUDENTS', 'VIEW_OWN_PROFILE'],
  STUDENT: ['VIEW_OWN_PROFILE'],
};

describe('role permissions', () => {
  it.each(Object.keys(MATRIX) as Role[])('%s has exactly its permissions', (role) => {
    expect([...ROLE_PERMISSIONS[role]].sort()).toEqual([...MATRIX[role]].sort());
  });

  it('knows every permission', () => {
    const all = new Set(Object.values(P));
    Object.values(ROLE_PERMISSIONS).flat().forEach((permission) => expect(all.has(permission)).toBe(true));
  });

  it('has no permissions without a role', () => {
    expect(permissionsOf(undefined)).toEqual([]);
  });
});

describe('pickRole', () => {
  it('takes the first recognised role', () => {
    expect(pickRole(['JANITOR', 'TEACHER'])).toBe('TEACHER');
  });

  it('is undefined for missing or unknown roles', () => {
    expect(pickRole(undefined)).toBeUndefined();
    expect(pickRole('TEACHER')).toBeUndefined();
    expect(pickRole(['JANITOR'])).toBeUndefined();
  });
});
