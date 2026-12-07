import { useEffect } from 'react';
import { Outlet } from 'react-router-dom';
import NoAccessPage from '../pages/NoAccessPage';
import { useAuth } from './AuthContext';

/** Signed out: go to Entra to sign in. Signed in but without an SMS role: show the "no access yet" page. */
export default function RequireAuth() {
  const { user, signIn } = useAuth();

  useEffect(() => {
    if (!user) signIn();
  }, [user, signIn]);

  if (!user) return <p className="container py-5">Signing in...</p>;
  if (!user.role) return <NoAccessPage />;
  return <Outlet />;
}
