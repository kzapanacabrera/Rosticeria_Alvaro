export interface UserBranch {
  id: string;
  name: string;
}
export interface UserRole {
  id: string;
  code: string;
  name: string;
}
export interface UserOptions {
  currentUserId: string;
  branches: UserBranch[];
  roles: UserRole[];
}
export interface Assignment {
  branchId: string;
  branchName: string;
  roleId: string;
  roleCode: string;
  roleName: string;
  active: boolean;
  branchActive: boolean;
}
export interface ManagedUser {
  id: string;
  fullName: string;
  username: string;
  active: boolean;
  revision: string;
  lastLogin: string | null;
  assignments: Assignment[];
}
export interface UserPage {
  items: ManagedUser[];
  page: number;
  size: number;
  total: string;
}
export interface UserProfile {
  fullName: string;
  username: string;
  active: boolean;
  revision: string | null;
  assignments: { branchId: string; roleId: string }[];
}
