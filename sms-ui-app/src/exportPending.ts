// "Export pending": the profiles waiting for their sign-in account, as the CSV the operator feeds to
// sms-ops new-users-from-csv.ps1 (phase 1, manual provisioning).

export interface PendingRow {
  email: string;
  firstName: string;
  lastName: string;
  role: string;
  subscriptionId: string;
  schoolId: string;
}

const HEADER = ['email', 'firstName', 'lastName', 'role', 'subscriptionId', 'schoolId'] as const;

function cell(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

export function toCsv(rows: readonly PendingRow[]): string {
  const lines = rows.map((row) => HEADER.map((column) => cell(row[column])).join(','));
  return [HEADER.join(','), ...lines].join('\r\n') + '\r\n';
}

export function downloadCsv(filename: string, csv: string) {
  const url = URL.createObjectURL(new Blob([csv], { type: 'text/csv;charset=utf-8' }));
  const link = document.createElement('a');
  link.href = url;
  link.download = filename;
  link.click();
  URL.revokeObjectURL(url);
}
