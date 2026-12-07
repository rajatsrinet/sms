import { Link, Outlet } from 'react-router-dom';
import { useAuth } from './AuthContext';
import type { Permission } from './permissions';

/** Renders the child routes when the user holds any of the permissions, otherwise a "Not allowed" notice. */
export default function RequirePermission({ any }: { any: readonly Permission[] }) {
  const { hasAnyPermission } = useAuth();

  if (!hasAnyPermission(...any)) {
    return (
      <div className="container py-5">
        <div className="alert alert-warning" role="alert">
          Not allowed. Your role does not give you access to this page.
        </div>
        <Link to="/">Back to the home page</Link>
      </div>
    );
  }
  return <Outlet />;
}
