export interface Branch {
  id: string;
  name: string;
  roleCode: string;
  roleName: string;
  permissions: string[];
}
export interface Session {
  user: { id: string; fullName: string };
  branches: Branch[];
  activeBranch: Branch | null;
  demo: boolean;
}
export interface Workspace {
  title: string;
  message: string;
  tasks: {
    key: string;
    title: string;
    description: string;
    available: boolean;
  }[];
}
