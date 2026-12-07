import { useState } from 'react';
import { Link, NavLink } from 'react-router-dom';
import { useAuth } from '../auth/AuthContext';
import { visibleMenu, type MenuGroup } from '../menu';
import SchoolSwitcher from './SchoolSwitcher';

function Dropdown({ group }: { group: MenuGroup }) {
  const [open, setOpen] = useState(false);
  return (
    <li className="nav-item dropdown">
      <button type="button" className="nav-link dropdown-toggle btn btn-link" onClick={() => setOpen(!open)}>
        {group.label}
      </button>
      <ul className={`dropdown-menu${open ? ' show' : ''}`}>
        {group.items.map((item) => (
          <li key={item.to}>
            <NavLink className="dropdown-item" to={item.to} onClick={() => setOpen(false)}>
              {item.label}
            </NavLink>
          </li>
        ))}
      </ul>
    </li>
  );
}

/** The menu shows only what the signed-in user's role allows (hiding is for usability, the services decide). */
export default function NavBar() {
  const { user, hasAnyPermission, isSubscriptionWide, signIn, signOut } = useAuth();
  const menu = visibleMenu(Boolean(user?.role), hasAnyPermission);

  return (
    <nav className="navbar navbar-expand navbar-dark bg-dark px-3">
      <Link className="navbar-brand" to="/">
        School Management
      </Link>
      <ul className="navbar-nav me-auto">
        {menu.map((group) =>
          group.label ? (
            <Dropdown key={group.label} group={group} />
          ) : (
            group.items.map((item) => (
              <li className="nav-item" key={item.to}>
                <NavLink className="nav-link" to={item.to} end={item.to === '/'}>
                  {item.label}
                </NavLink>
              </li>
            ))
          ),
        )}
      </ul>
      <div className="d-flex align-items-center text-light">
        {user?.role && isSubscriptionWide && <SchoolSwitcher />}
        {user ? (
          <>
            <span className="me-2">{user.name || user.email}</span>
            {user.role && <span className="badge text-bg-secondary me-3">{user.role}</span>}
            <button type="button" className="btn btn-outline-light btn-sm" onClick={signOut}>
              Sign out
            </button>
          </>
        ) : (
          <button type="button" className="btn btn-outline-light btn-sm" onClick={signIn}>
            Sign in
          </button>
        )}
      </div>
    </nav>
  );
}
