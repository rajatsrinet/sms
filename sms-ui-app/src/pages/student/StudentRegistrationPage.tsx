import { useState, type FormEvent } from 'react';
import { toProblem, type ApiProblem } from '../../api/http';
import { registerStudent } from '../../api/studentApi';
import type { Student } from '../../api/types';
import FormError from '../../components/FormError';

const EMPTY = { email: '', firstName: '', lastName: '', dateOfBirth: '' };

export default function StudentRegistrationPage() {
  const [form, setForm] = useState(EMPTY);
  const [created, setCreated] = useState<Student>();
  const [problem, setProblem] = useState<ApiProblem>();
  const [saving, setSaving] = useState(false);

  const change = (field: keyof typeof EMPTY) => (event: { target: { value: string } }) =>
    setForm({ ...form, [field]: event.target.value });

  async function submit(event: FormEvent) {
    event.preventDefault();
    setSaving(true);
    setProblem(undefined);
    setCreated(undefined);
    try {
      setCreated(await registerStudent(form));
      setForm(EMPTY);
    } catch (error) {
      setProblem(toProblem(error));
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="container py-4" style={{ maxWidth: 560 }}>
      <h1 className="h3">Student registration</h1>
      <p className="text-muted">
        This creates the student's profile. The student can sign in once their account has been set up.
      </p>
      <FormError problem={problem} />
      {created && (
        <div className="alert alert-success" role="status">
          {created.firstName} {created.lastName} was registered ({created.status}).
        </div>
      )}
      <form onSubmit={submit}>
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
          <label className="form-label" htmlFor="dateOfBirth">Date of birth</label>
          <input id="dateOfBirth" type="date" className="form-control" required value={form.dateOfBirth}
            onChange={change('dateOfBirth')} />
        </div>
        <button type="submit" className="btn btn-primary" disabled={saving}>
          {saving ? 'Saving...' : 'Register student'}
        </button>
      </form>
    </div>
  );
}
