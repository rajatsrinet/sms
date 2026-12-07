import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { toProblem, type ApiProblem } from '../../api/http';
import { searchStaff } from '../../api/staffApi';
import type { PageResponse, ProfileStatus, Staff } from '../../api/types';
import { useSchools } from '../../api/useSchools';
import { useAuth } from '../../auth/AuthContext';
import { STAFF_REGISTRATION, type StaffRole } from '../../auth/permissions';
import FormError from '../../components/FormError';
import Pager from '../../components/Pager';
import { downloadCsv, toCsv } from '../../exportPending';

const PAGE_SIZE = 10;

export default function StaffListPage() {
  const { user, hasAnyPermission, isSubscriptionWide, selectedSchoolId } = useAuth();
  const { nameOf } = useSchools(isSubscriptionWide);
  const [name, setName] = useState('');
  const [role, setRole] = useState<StaffRole | ''>('');
  const [status, setStatus] = useState<ProfileStatus | ''>('');
  const [pageNo, setPageNo] = useState(0);
  const [result, setResult] = useState<PageResponse<Staff>>();
  const [problem, setProblem] = useState<ApiProblem>();

  const load = useCallback(
    async (page: number) => {
      setProblem(undefined);
      try {
        setResult(
          await searchStaff({
            pageNo: page,
            pageSize: PAGE_SIZE,
            name: name || undefined,
            role: role || undefined,
            status: status || undefined,
          }),
        );
      } catch (error) {
        setProblem(toProblem(error));
      }
    },
    [name, role, status],
  );

  // reload when the page, the filters or the chosen school change
  useEffect(() => {
    void load(pageNo);
  }, [load, pageNo, selectedSchoolId]);

  function applyFilters(event: FormEvent) {
    event.preventDefault();
    if (pageNo === 0) void load(0);
    else setPageNo(0);
  }

  async function exportPending() {
    try {
      const pending = await searchStaff({ pageNo: 0, pageSize: 100, status: 'PENDING_LOGIN' });
      downloadCsv(
        'pending-staff.csv',
        toCsv(
          pending.content.map((member) => ({
            email: member.email,
            firstName: member.firstName,
            lastName: member.lastName,
            role: member.role,
            subscriptionId: user?.subscriptionId ?? '',
            schoolId: member.schoolId,
          })),
        ),
      );
    } catch (error) {
      setProblem(toProblem(error));
    }
  }

  return (
    <div className="container py-4">
      <div className="d-flex justify-content-between align-items-center mb-3">
        <h1 className="h3 mb-0">Staff</h1>
        {hasAnyPermission(...STAFF_REGISTRATION) && (
          <button type="button" className="btn btn-outline-secondary btn-sm" onClick={exportPending}>
            Export pending
          </button>
        )}
      </div>

      <form className="row g-2 mb-3" onSubmit={applyFilters}>
        <div className="col-sm-4">
          <input className="form-control" placeholder="Name" aria-label="Name" value={name}
            onChange={(event) => setName(event.target.value)} />
        </div>
        <div className="col-sm-3">
          <select className="form-select" aria-label="Role" value={role}
            onChange={(event) => setRole(event.target.value as StaffRole | '')}>
            <option value="">Any role</option>
            <option value="ADMIN">Admin</option>
            <option value="PRINCIPAL">Principal</option>
            <option value="TEACHER">Teacher</option>
          </select>
        </div>
        <div className="col-sm-3">
          <select className="form-select" aria-label="Status" value={status}
            onChange={(event) => setStatus(event.target.value as ProfileStatus | '')}>
            <option value="">Any status</option>
            <option value="PENDING_LOGIN">Pending login</option>
            <option value="ACTIVE">Active</option>
            <option value="INACTIVE">Inactive</option>
          </select>
        </div>
        <div className="col-sm-2">
          <button type="submit" className="btn btn-primary w-100">Search</button>
        </div>
      </form>

      <FormError problem={problem} />
      <table className="table table-striped">
        <thead>
          <tr>
            <th>Name</th>
            <th>Email</th>
            <th>Role</th>
            <th>Designation</th>
            {isSubscriptionWide && <th>School</th>}
            <th>Status</th>
          </tr>
        </thead>
        <tbody>
          {result?.content.map((member) => (
            <tr key={member.id}>
              <td>{member.firstName} {member.lastName}</td>
              <td>{member.email}</td>
              <td>{member.role}</td>
              <td>{member.designation}</td>
              {isSubscriptionWide && <td>{nameOf(member.schoolId)}</td>}
              <td>{member.status}</td>
            </tr>
          ))}
          {result && result.content.length === 0 && (
            <tr>
              <td colSpan={isSubscriptionWide ? 6 : 5} className="text-center text-muted">No staff found</td>
            </tr>
          )}
        </tbody>
      </table>
      {result && (
        <Pager pageNo={result.pageNo} totalPages={result.totalPages} totalElements={result.totalElements}
          onChange={setPageNo} />
      )}
    </div>
  );
}
