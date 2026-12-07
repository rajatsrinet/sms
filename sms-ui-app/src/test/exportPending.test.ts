import { describe, expect, it } from 'vitest';
import { toCsv } from '../exportPending';

describe('toCsv', () => {
  it('writes a header and one line per profile', () => {
    const csv = toCsv([
      { email: 'a@x.com', firstName: 'Asha', lastName: 'Rao', role: 'STUDENT', subscriptionId: 's1', schoolId: 'c1' },
    ]);
    expect(csv).toBe(
      'email,firstName,lastName,role,subscriptionId,schoolId\r\na@x.com,Asha,Rao,STUDENT,s1,c1\r\n',
    );
  });

  it('quotes values with commas, quotes and line breaks', () => {
    const csv = toCsv([
      { email: 'a@x.com', firstName: 'Anna, Maria', lastName: 'O"Neil', role: 'TEACHER', subscriptionId: 's', schoolId: 'c' },
    ]);
    expect(csv).toContain('"Anna, Maria","O""Neil"');
  });

  it('is only the header when nothing is pending', () => {
    expect(toCsv([])).toBe('email,firstName,lastName,role,subscriptionId,schoolId\r\n');
  });
});
