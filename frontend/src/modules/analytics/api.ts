import client from "../../api/client";
import { Period } from "../../shared/periods";
import { Dashboard } from "./types";
export const dashboardApi = {
  read: async (branch: string, period: Period) =>
    (
      await client.get<Dashboard>(`/api/v1/reports/dashboard/${branch}`, {
        params: period,
      })
    ).data,
};
