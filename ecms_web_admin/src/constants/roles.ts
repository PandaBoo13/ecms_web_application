export const ROLE = {
  ADMIN: 'ADMIN',
  INSTRUCTOR: 'INSTRUCTOR',
  STUDENT: 'STUDENT',
  LEAD: 'LEAD',
  CONSULTANT: 'CONSULTANT',
  CONSULTANT_MANAGER: 'CONSULTANT_MANAGER',
  ACCOUNTANT: 'ACCOUNTANT',
} as const;

export type RoleCode = (typeof ROLE)[keyof typeof ROLE];

export const ROLE_LABEL: Record<string, string> = {
  ADMIN: 'Quản trị viên',
  INSTRUCTOR: 'Giảng viên',
  STUDENT: 'Học viên',
  LEAD: 'Tư vấn viên',
  CONSULTANT: 'Tư vấn viên',
  CONSULTANT_MANAGER: 'Quản lý tư vấn viên',
  ACCOUNTANT: 'Kế toán',
};
