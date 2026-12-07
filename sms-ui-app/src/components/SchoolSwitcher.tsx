import { useSchools } from '../api/useSchools';
import { useAuth } from '../auth/AuthContext';

/** Subscription admins pick one school, or all schools of their subscription. */
export default function SchoolSwitcher() {
  const { selectedSchoolId, setSelectedSchoolId } = useAuth();
  const { schools, failed } = useSchools();

  return (
    <select
      className="form-select form-select-sm me-3"
      style={{ width: 'auto' }}
      aria-label="School"
      value={selectedSchoolId}
      onChange={(event) => setSelectedSchoolId(event.target.value)}
      title={failed ? 'The schools could not be loaded' : undefined}
    >
      <option value="">All schools</option>
      {schools.map((school) => (
        <option key={school.id} value={school.id}>
          {school.name}
        </option>
      ))}
    </select>
  );
}
