import type { StaffRole } from '../auth/permissions';

export interface PageResponse<T> {
  content: T[];
  pageNo: number;
  pageSize: number;
  totalElements: number;
  totalPages: number;
}

export type ProfileStatus = 'PENDING_LOGIN' | 'ACTIVE' | 'INACTIVE';

export interface Student {
  id: string;
  schoolId: string;
  userId: string | null;
  email: string;
  firstName: string;
  lastName: string;
  dateOfBirth: string;
  status: ProfileStatus;
  createdAt: string;
}

export interface Staff {
  id: string;
  schoolId: string;
  userId: string | null;
  email: string;
  firstName: string;
  lastName: string;
  role: StaffRole;
  designation: string | null;
  joiningDate: string | null;
  status: ProfileStatus;
  createdAt: string;
}

export interface School {
  id: string;
  code: string;
  name: string;
}

export interface CreateStudentRequest {
  email: string;
  firstName: string;
  lastName: string;
  dateOfBirth: string;
}

export interface CreateStaffRequest {
  email: string;
  firstName: string;
  lastName: string;
  role: StaffRole;
  designation?: string;
  joiningDate?: string;
}

export interface SearchRequest {
  pageNo?: number;
  pageSize?: number;
  name?: string;
  status?: ProfileStatus;
}

export interface SearchStaffRequest extends SearchRequest {
  role?: StaffRole;
}
