import { http } from './http';
import type { CreateStaffRequest, PageResponse, School, SearchStaffRequest, Staff } from './types';

/** `schoolId` is for subscription admins, who must say which school the profile belongs to. */
export async function registerStaff(request: CreateStaffRequest, schoolId?: string): Promise<Staff> {
  const headers = schoolId ? { 'X-School-Id': schoolId } : undefined;
  return (await http().post<Staff>('/sms/staff/profile', request, { headers })).data;
}

export async function searchStaff(request: SearchStaffRequest): Promise<PageResponse<Staff>> {
  return (await http().post<PageResponse<Staff>>('/sms/staff/search', request)).data;
}

export async function myStaffProfile(): Promise<Staff> {
  return (await http().get<Staff>('/sms/staff/me')).data;
}

export async function listSchools(): Promise<School[]> {
  return (await http().get<School[]>('/sms/schools')).data;
}
