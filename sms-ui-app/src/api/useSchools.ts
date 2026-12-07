import { useEffect, useState } from 'react';
import { listSchools } from './staffApi';
import type { School } from './types';

/** The schools of the signed-in user's subscription (for the switcher, selectors and school names). */
export function useSchools(enabled = true) {
  const [schools, setSchools] = useState<School[]>([]);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (!enabled) return;
    let active = true;
    listSchools()
      .then((result) => active && setSchools(result))
      .catch(() => active && setFailed(true));
    return () => {
      active = false;
    };
  }, [enabled]);

  const nameOf = (schoolId: string) => schools.find((school) => school.id === schoolId)?.name ?? schoolId;
  return { schools, failed, nameOf };
}
