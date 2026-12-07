import { useState, type FormEvent } from 'react';
import { toProblem, type ApiProblem } from '../../api/http';
import { registerStaff } from '../../api/staffApi';
import type { Staff } from '../../api/types';
import { useSchools } from '../../api/useSchools';
import { useAuth } from '../../auth/AuthContext';
import { STAFF_ROLE_PERMISSION, type StaffRole } from '../../auth/permissions';
import FormError from '../../components/FormError';

const EMPTY = { email: '', firstName: '', lastName: '', designation: '', joiningDate: '' };

export default function StaffRegistrationPage() {
  const { hasPermission, isSubscriptionWide } = useAuth();
  const { schools } = useSchools(isSubscriptionWide);

  // only the roles this user may create
  const allowedRoles = (Object.keys(STAFF_ROLE_PERMISSION) as StaffRole[]).filter((role) =>
    hasPermission(STAFF_ROLE_PERMISSION[role]),
  );

  const [form, setForm] = useState(EMPTY);
  const [role, setRole] = useState<StaffRole | ''>(allowedRoles[0] ?? '');
  const [schoolId, setSchoolId] = useState('');
  const [created, setCreated] = useState<Staff>();
  const [problem, setProblem] = useState<ApiProblem>();
  const [saving, setSaving] = useState(false);

  const change = (field: keyof typeof EMPTY) => (event: { target: { value: string } }) =>
    setForm({ ...form, [field]: event.target.value });

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!role) return;
    setSaving(true);
    setProblem(undefined);
    setCreated(undefined);
    try {
      setCreated(
        await registerStaff(
          {
            email: form.email,
            firstName: form.firstName,
            lastName: form.lastName,
            role,
            designation: form.designation || undefined,
            joiningDate: form.joiningDate || undefined,
          },
          isSubscriptionWide ? schoolId : undefined,
        ),
      );
      setForm(EMPTY);
    } catch (error) {
      setProblem(toProblem(error));
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="container py-4" style={{ maxWidth: 560 }}>
      <h1 className="h3">Staff registration</h1>
      <p className="text-muted">
        This creates the staff member's profile. They can sign in once their account has been set up.
      </p>
      <FormError problem={problem} />
      {created && (
        <div className="alert alert-success" role="status">
          {created.firstName} {created.lastName} was registered as {created.role} ({created.status}).
        </div>
      )}
      <form onSubmit={submit}>
        {isSubscriptionWide && (
          <div className="mb-3">
            <label className="form-label" htmlFor="school">School</label>
            <select id="school" className="form-select" required value={schoolId}
              onChange={(event) => setSchoolId(event.target.value)}>
              <option value="">Choose a school</option>
              {schools.map((school) => (
                <option key={school.id} value={school.id}>{school.name}</option>
              ))}
            </select>
          </div>
        )}
        <div className="mb-3">
          <label className="form-label" htmlFor="role">Role</label>
          <select id="role" className="form-select" required value={role}
            onChange={(event) => setRole(event.target.value as StaffRole)}>
            {allowedRoles.map((allowed) => (
              <option key={allowed} value={allowed}>{allowed}</option>
            ))}
          </select>
        </div>
        <div className="mb-3">
          <label className="form-label" htmlFor="firstName">First name</label>
          <input id="firstName" className="form-control" required value={form.firstName} onChange={change('firstName')} />
        </div>
        <div className="mb-3">
          <label className="form-label" htmlFor="lastName">Last name</label>
          <input id="lastName" className="form-control" required value={form.lastName} onChange={change('lastName')} />
        </div>
        <div className="mb-3">
          <label className="form-label" htmlFor="email">Email</label>
          <input id="email" type="email" className="form-control" required value={form.email} onChange={change('email')} />
        </div>
        <div className="mb-3">
          <label className="form-label" htmlFor="designation">Designation (for example the subject)</label>
          <input id="designation" className="form-control" value={form.designation} onChange={change('designation')} />
        </div>
        <div className="mb-3">
          <label className="form-label" htmlFor="joiningDate">Joining date</label>
          <input id="joiningDate" type="date" className="form-control" value={form.joiningDate}
            onChange={change('joiningDate')} />
        </div>
        <button type="submit" className="btn btn-primary" disabled={saving || !role}>
          {saving ? 'Saving...' : 'Register staff member'}
        </button>
      </form>
    </div>
  );
}
