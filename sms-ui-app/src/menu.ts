import { P, STAFF_REGISTRATION, type Permission } from './auth/permissions';

/** 'public': also when signed out. 'auth': any signed-in user. Otherwise: any of these permissions. */
export type Access = 'public' | 'auth' | readonly Permission[];

export interface MenuItem {
  label: string;
  to: string;
  access: Access;
}

export interface MenuGroup {
  /** A label makes the group a dropdown. */
  label?: string;
  items: MenuItem[];
}

// Section 3.4 of the architecture document.
const MENU: MenuGroup[] = [
  { items: [{ label: 'Home', to: '/', access: 'auth' }] },
  {
    label: 'Registration',
    items: [
      { label: 'Student Registration', to: '/student/registration', access: [P.REGISTER_STUDENT] },
      { label: 'Staff Registration', to: '/staff/registration', access: STAFF_REGISTRATION },
    ],
  },
  {
    label: 'Show Details',
    items: [
      { label: 'Show Students', to: '/student/display', access: [P.VIEW_STUDENTS] },
      { label: 'Show Staff', to: '/staff/display', access: [P.VIEW_STAFF] },
    ],
  },
  { items: [{ label: 'My Profile', to: '/profile', access: [P.VIEW_OWN_PROFILE] }] },
  { items: [{ label: 'Contact Us', to: '/contact', access: 'public' }] },
];

/** The menu a user may see. A group without visible items disappears. */
export function visibleMenu(
  signedIn: boolean,
  hasAnyPermission: (...permissions: readonly Permission[]) => boolean,
): MenuGroup[] {
  const allowed = (access: Access) => {
    if (access === 'public') return true;
    if (!signedIn) return false;
    return access === 'auth' || hasAnyPermission(...access);
  };
  return MENU.map((group) => ({ ...group, items: group.items.filter((item) => allowed(item.access)) })).filter(
    (group) => group.items.length > 0,
  );
}
