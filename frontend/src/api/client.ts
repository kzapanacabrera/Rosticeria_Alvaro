import axios, { AxiosError, AxiosInstance, AxiosResponse } from "axios";

export interface ProblemDetails {
  title: string;
  status: number;
  detail: string;
  instance: string;
  timestamp: string;
  invalidParams?: Record<string, string>;
}

export class ApiError extends Error {
  public readonly status: number;
  public readonly problem: ProblemDetails;

  constructor(problem: ProblemDetails) {
    super(problem.detail || problem.title || "Error de API");
    this.name = "ApiError";
    this.status = problem.status;
    this.problem = problem;
  }
}

const apiClient: AxiosInstance = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || "",
  timeout: 10000,
  withCredentials: true,
  headers: {
    "Content-Type": "application/json",
    Accept: "application/json",
  },
});

apiClient.interceptors.response.use(
  (response: AxiosResponse) => response,
  (error: AxiosError<ProblemDetails>) => {
    if (
      error.response?.status === 401 &&
      !error.config?.url?.endsWith("/login")
    ) {
      window.dispatchEvent(new Event("spiedo:unauthorized"));
    }
    if (
      error.response?.data &&
      typeof error.response.data === "object" &&
      typeof error.response.data.status === "number"
    ) {
      return Promise.reject(new ApiError(error.response.data));
    }
    const fallbackProblem: ProblemDetails = {
      title: error.message || "Error de red o conexión",
      status: error.response?.status || 500,
      detail: "No se pudo completar la solicitud con el servidor SpiedoPOS.",
      instance: error.config?.url || "",
      timestamp: new Date().toISOString(),
    };
    return Promise.reject(new ApiError(fallbackProblem));
  },
);

export default apiClient;
