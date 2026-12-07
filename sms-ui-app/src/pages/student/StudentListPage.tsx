import { useCallback, useEffect, useState, type FormEvent } from 'react';
import { toProblem, type ApiProblem } from '../../api/http';
import { searchStudents } from '../../api/studentApi';
import type { PageResponse, ProfileStatus, Student } from '../../api/types';
import { useSchools } from '../../api/useSchools';
import { useAuth } from '../../auth/AuthContext';
import { P } from '../../auth/permissions';
import FormError from '../../components/FormError';
import Pager from '../../components/Pager';
import { downloadCsv, toCsv } from '../../exportPending';

const PAGE_SIZE = 10;

export default function StudentListPage() {
  const { user, hasPermission, isSubscriptionWide, selectedSchoolId } = useAuth();
  const { nameOf } = useSchools(isSubscriptionWide);
  const [name, setName] = useState('');
  const [status, setStatus] = useState<ProfileStatus | ''>('');
  const [pageNo, setPageNo] = useState(0);
  const [result, setResult] = useState<PageResponse<Student>>();
  const [problem, setProblem] = useState<ApiProblem>();

  const load = useCallback(
    async (page: number) => {
      setProblem(undefined);
      try {
        setResult(await searchStudents({ pageNo: page, pageSize: PAGE_SIZE, name: name || undefined, status: status || undefined }));
      } catch (error) {
        setProblem(toProblem(error));
      }
    },
    [name, status],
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
      const pending = await searchStudents({ pageNo: 0, pageSize: 100, status: 'PENDING_LOGIN' });
      downloadCsv(
        'pending-students.csv',
        toCsv(
          pending.content.map((student) => ({
            email: student.email,
            firstName: student.firstName,
            lastName: student.lastName,
            role: 'STUDENT',
            subscriptionId: user?.subscriptionId ?? '',
            schoolId: student.schoolId,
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
        <h1 className="h3 mb-0">Students</h1>
        {hasPermission(P.REGISTER_STUDENT) && (
          <button type="button" className="btn btn-outline-secondary btn-sm" onClick={exportPending}>
            Export pending
          </button>
        )}
      </div>

      <form className="row g-2 mb-3" onSubmit={applyFilters}>
        <div className="col-sm-5">
          <input className="form-control" placeholder="Name" aria-label="Name" value={name}
            onChange={(event) => setName(event.target.value)} />
        </div>
        <div className="col-sm-4">
          <select className="form-select" aria-label="Status" value={status}
            onChange={(event) => setStatus(event.target.value as ProfileStatus | '')}>
            <option value="">Any status</option>
            <option value="PENDING_LOGIN">Pending login</option>
            <option value="ACTIVE">Active</option>
            <option value="INACTIVE">Inactive</option>
          </select>
        </div>
        <div className="col-sm-3">
          <button type="submit" className="btn btn-primary w-100">Search</button>
        </div>
      </form>

      <FormError problem={problem} />
      <table className="table table-striped">
        <thead>
          <tr>
            <th>Name</th>
            <th>Email</th>
            <th>Date of birth</th>
            {isSubscriptionWide && <th>School</th>}
            <th>Status</th>
          </tr>
        </thead>
        <tbody>
          {result?.content.map((student) => (
            <tr key={student.id}>
              <td>{student.firstName} {student.lastName}</td>
              <td>{student.email}</td>
              <td>{student.dateOfBirth}</td>
              {isSubscriptionWide && <td>{nameOf(student.schoolId)}</td>}
              <td>{student.status}</td>
            </tr>
          ))}
          {result && result.content.length === 0 && (
            <tr>
              <td colSpan={isSubscriptionWide ? 5 : 4} className="text-center text-muted">No students found</td>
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
