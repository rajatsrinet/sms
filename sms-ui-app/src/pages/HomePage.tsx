import { useAuth } from '../auth/AuthContext';
import { useSchools } from '../api/useSchools';

export default function HomePage() {
  const { user } = useAuth();
  const { nameOf } = useSchools(Boolean(user?.schoolId));

  return (
    <div className="container py-4">
      <h1 className="h3">Welcome{user?.name ? `, ${user.name}` : ''}</h1>
      <p className="text-muted">
        You are signed in as <strong>{user?.role}</strong>
        {user?.schoolId ? <> at <strong>{nameOf(user.schoolId)}</strong></> : ' for your whole subscription'}.
      </p>
      <p>Use the menu to register people or look up students and staff, depending on what your role allows.</p>
    </div>
  );
}
