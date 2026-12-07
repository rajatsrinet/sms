import { useEffect, useState } from 'react';
import { isNotFound, toProblem, type ApiProblem } from '../api/http';
import { myStaffProfile } from '../api/staffApi';
import { myStudentProfile } from '../api/studentApi';
import type { Staff, Student } from '../api/types';
import { useSchools } from '../api/useSchools';
import { useAuth } from '../auth/AuthContext';
import FormError from '../components/FormError';

export default function ProfilePage() {
  const { user } = useAuth();
  const { nameOf } = useSchools(Boolean(user?.schoolId));
  const [profile, setProfile] = useState<Student | Staff>();
  const [missing, setMissing] = useState(false);
  const [problem, setProblem] = useState<ApiProblem>();

  const role = user?.role;
  const hasProfile = role === 'STUDENT' || role === 'ADMIN' || role === 'PRINCIPAL' || role === 'TEACHER';

  useEffect(() => {
    if (!hasProfile) return;
    let active = true;
    (role === 'STUDENT' ? myStudentProfile() : myStaffProfile())
      .then((result) => active && setProfile(result))
      .catch((error) => {
        if (!active) return;
        if (isNotFound(error)) setMissing(true);
        else setProblem(toProblem(error));
      });
    return () => {
      active = false;
    };
  }, [hasProfile, role]);

  return (
    <div className="container py-4">
      <h1 className="h3">My profile</h1>
      <dl className="row">
        <dt className="col-sm-3">Name</dt>
        <dd className="col-sm-9">{user?.name}</dd>
        <dt className="col-sm-3">Email</dt>
        <dd className="col-sm-9">{user?.email}</dd>
        <dt className="col-sm-3">Role</dt>
        <dd className="col-sm-9">{user?.role}</dd>
        <dt className="col-sm-3">School</dt>
        <dd className="col-sm-9">{user?.schoolId ? nameOf(user.schoolId) : 'All schools of your subscription'}</dd>
      </dl>

      <FormError problem={problem} />
      {missing && <div className="alert alert-warning">There is no profile for this account yet.</div>}
      {profile && (
        <dl className="row">
          <dt className="col-sm-3">Status</dt>
          <dd className="col-sm-9">{profile.status}</dd>
          {'dateOfBirth' in profile && (
            <>
              <dt className="col-sm-3">Date of birth</dt>
              <dd className="col-sm-9">{profile.dateOfBirth}</dd>
            </>
          )}
          {'designation' in profile && profile.designation && (
            <>
              <dt className="col-sm-3">Designation</dt>
              <dd className="col-sm-9">{profile.designation}</dd>
            </>
          )}
        </dl>
      )}
    </div>
  );
}
