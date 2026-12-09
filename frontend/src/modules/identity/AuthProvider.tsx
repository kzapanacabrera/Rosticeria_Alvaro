import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useState,
  ReactNode,
} from "react";
import { ApiError } from "../../api/client";
import { identityApi } from "./api";
import { Session } from "./types";

interface AuthState {
  session: Session | null;
  loading: boolean;
  connectionError: boolean;
  refresh: () => Promise<void>;
  login: (username: string, password: string) => Promise<void>;
  selectBranch: (id: string) => Promise<void>;
  logout: () => Promise<void>;
}
const AuthContext = createContext<AuthState | null>(null);
async function readSession() {
  try {
    return { session: await identityApi.me(), connectionError: false };
  } catch (error) {
    return {
      session: null,
      connectionError: !(error instanceof ApiError && error.status === 401),
    };
  }
}
export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(null);
  const [loading, setLoading] = useState(true);
  const [connectionError, setConnectionError] = useState(false);
  const refresh = useCallback(async () => {
    const result = await readSession();
    setSession(result.session);
    setConnectionError(result.connectionError);
    setLoading(false);
  }, []);
  useEffect(() => {
    let active = true;
    void readSession().then((result) => {
      if (active) {
        setSession(result.session);
        setConnectionError(result.connectionError);
        setLoading(false);
      }
    });
    return () => {
      active = false;
    };
  }, []);
  useEffect(() => {
    const expired = () => {
      setSession(null);
    };
    window.addEventListener("spiedo:unauthorized", expired);
    return () => window.removeEventListener("spiedo:unauthorized", expired);
  }, []);
  return (
    <AuthContext.Provider
      value={{
        session,
        loading,
        connectionError,
        refresh,
        login: async (username, password) => {
          setSession(await identityApi.login(username, password));
          setConnectionError(false);
        },
        selectBranch: async (id) => {
          setSession(await identityApi.selectBranch(id));
        },
        logout: async () => {
          await identityApi.logout();
          setSession(null);
        },
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}
export function useAuth() {
  const value = useContext(AuthContext);
  if (!value) throw new Error("Se necesita AuthProvider");
  return value;
}
