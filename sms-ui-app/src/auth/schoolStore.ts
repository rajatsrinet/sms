// The school a subscription admin has chosen in the school switcher ("" = all schools).
// Kept outside React so the axios interceptor can read it. Per-tab convenience only.

const KEY = 'sms.selectedSchool';

let selected = read();

function read(): string {
  try {
    return sessionStorage.getItem(KEY) ?? '';
  } catch {
    return '';
  }
}

export function getSelectedSchool(): string {
  return selected;
}

export function setSelectedSchool(schoolId: string) {
  selected = schoolId;
  try {
    sessionStorage.setItem(KEY, schoolId);
  } catch {
    // storage may be unavailable (private window); the value then lives for this page load only
  }
}
