import { http } from './http';
import type { CreateStudentRequest, PageResponse, SearchRequest, Student } from './types';

export async function registerStudent(request: CreateStudentRequest): Promise<Student> {
  return (await http().post<Student>('/sms/student/profile', request)).data;
}

export async function searchStudents(request: SearchRequest): Promise<PageResponse<Student>> {
  return (await http().post<PageResponse<Student>>('/sms/student/search', request)).data;
}

export async function myStudentProfile(): Promise<Student> {
  return (await http().get<Student>('/sms/student/me')).data;
}
