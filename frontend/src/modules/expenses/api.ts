import client from "../../api/client";
import { csrfHeaders } from "../../api/csrf";
import { Period } from "../../shared/periods";
export interface ExpenseInput {
  operationId: string;
  categoryId: string;
  date: string;
  concept: string;
  amount: string;
  disbursement: string;
  receipt: string | null;
}
export interface Expense {
  id: string;
  operationId: string | null;
  categoryId: string;
  category: string;
  date: string;
  concept: string;
  amount: string;
  disbursement: string;
  receipt: string | null;
  paid: string;
  outstanding: string;
  voided: boolean;
}
export interface ExpensePage {
  items: Expense[];
  page: number;
  size: number;
  total: string;
}
export const expenseApi = {
  metadata: async (branch: string) =>
    (
      await client.get<{
        categories: { id: string; name: string }[];
        canRecord: boolean;
      }>(`/api/v1/expenses/${branch}/metadata`)
    ).data,
  list: async (branch: string, period: Period, page: number) =>
    (
      await client.get<ExpensePage>(`/api/v1/expenses/${branch}`, {
        params: { ...period, page },
      })
    ).data,
  create: async (branch: string, input: ExpenseInput) =>
    (
      await client.post<Expense>(`/api/v1/expenses/${branch}`, input, {
        headers: await csrfHeaders(),
      })
    ).data,
  operation: async (branch: string, key: string) =>
    (await client.get<Expense>(`/api/v1/expenses/${branch}/operations/${key}`))
      .data,
};
