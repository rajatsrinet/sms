// Mirrors RolePermissions in common-service and the matrix in section 3.3 of
// .claude/docs/system-architecture-and-design.md. Keep the three identical.
// The UI uses it only to show or hide things; the services make the real decision.

export const P = {
  REGISTER_ADMIN: 'REGISTER_ADMIN',
  REGISTER_PRINCIPAL: 'REGISTER_PRINCIPAL',
  REGISTER_TEACHER: 'REGISTER_TEACHER',
  REGISTER_STUDENT: 'REGISTER_STUDENT',
  VIEW_STAFF: 'VIEW_STAFF',
  VIEW_STUDENTS: 'VIEW_STUDENTS',
  VIEW_OWN_PROFILE: 'VIEW_OWN_PROFILE',
} as const;

export type Permission = (typeof P)[keyof typeof P];

export const ROLES = ['SUPER_ADMIN', 'SUBSCRIPTION_ADMIN', 'ADMIN', 'PRINCIPAL', 'TEACHER', 'STUDENT'] as const;
export type Role = (typeof ROLES)[number];

export const ROLE_PERMISSIONS: Record<Role, readonly Permission[]> = {
  SUPER_ADMIN: [P.VIEW_OWN_PROFILE],
  SUBSCRIPTION_ADMIN: [P.REGISTER_ADMIN, P.VIEW_STAFF, P.VIEW_STUDENTS, P.VIEW_OWN_PROFILE],
  ADMIN: [
    P.REGISTER_ADMIN,
    P.REGISTER_PRINCIPAL,
    P.REGISTER_TEACHER,
    P.REGISTER_STUDENT,
    P.VIEW_STAFF,
    P.VIEW_STUDENTS,
    P.VIEW_OWN_PROFILE,
  ],
  PRINCIPAL: [P.REGISTER_TEACHER, P.REGISTER_STUDENT, P.VIEW_STAFF, P.VIEW_STUDENTS, P.VIEW_OWN_PROFILE],
  TEACHER: [P.VIEW_STUDENTS, P.VIEW_OWN_PROFILE],
  STUDENT: [P.VIEW_OWN_PROFILE],
};

/** Permissions that allow opening the staff registration page. */
export const STAFF_REGISTRATION: readonly Permission[] = [P.REGISTER_ADMIN, P.REGISTER_PRINCIPAL, P.REGISTER_TEACHER];

export type StaffRole = 'ADMIN' | 'PRINCIPAL' | 'TEACHER';

/** The staff roles a user may create, by the register permissions they hold. */
export const STAFF_ROLE_PERMISSION: Record<StaffRole, Permission> = {
  ADMIN: P.REGISTER_ADMIN,
  PRINCIPAL: P.REGISTER_PRINCIPAL,
  TEACHER: P.REGISTER_TEACHER,
};

export function permissionsOf(role: Role | undefined): readonly Permission[] {
  return role ? ROLE_PERMISSIONS[role] : [];
}

/** The first recognised role of the token's `roles` claim. */
export function pickRole(roles: unknown): Role | undefined {
  if (!Array.isArray(roles)) return undefined;
  return roles.find((r): r is Role => (ROLES as readonly string[]).includes(String(r)));
}
