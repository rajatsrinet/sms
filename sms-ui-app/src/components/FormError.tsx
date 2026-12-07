import type { ApiProblem } from '../api/http';

/** The message of a failed call and, below it, the field errors the service reported. */
export default function FormError({ problem }: { problem: ApiProblem | undefined }) {
  if (!problem) return null;
  const fields = Object.entries(problem.fieldErrors);
  return (
    <div className="alert alert-danger" role="alert">
      {problem.message}
      {fields.length > 0 && (
        <ul className="mb-0">
          {fields.map(([field, message]) => (
            <li key={field}>
              {field}: {message}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
