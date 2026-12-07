import { useAuth } from '../auth/AuthContext';

/** Signed in with Entra, but the account has no SMS role yet (phase 1: the operator assigns it). */
export default function NoAccessPage() {
  const { user, signOut } = useAuth();

  return (
    <div className="container py-5">
      <div className="alert alert-info" role="alert">
        <h1 className="h5">No access yet</h1>
        <p className="mb-2">
          {user?.email ? <strong>{user.email}</strong> : 'This account'} is signed in but has no role in the School
          Management System yet. Ask your school administrator to finish setting up your access, then sign in again.
        </p>
        <button type="button" className="btn btn-outline-secondary btn-sm" onClick={signOut}>
          Sign out
        </button>
      </div>
    </div>
  );
}
