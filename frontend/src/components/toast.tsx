import {
  createContext,
  useCallback,
  useContext,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { AlertIcon, CheckIcon, CloseIcon } from "./icons";

type Tone = "success" | "error";
interface Toast {
  id: number;
  tone: Tone;
  message: string;
}
type Show = (message: string, tone?: Tone) => void;

const Context = createContext<Show>(() => {});

/** Short confirmations for completed actions; errors that need fixing stay inline. */
export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<Toast[]>([]);
  const next = useRef(0);
  const dismiss = useCallback(
    (id: number) => setToasts((list) => list.filter((t) => t.id !== id)),
    [],
  );
  const show = useCallback<Show>(
    (message, tone = "success") => {
      const id = ++next.current;
      setToasts((list) => [...list.slice(-2), { id, tone, message }]);
      setTimeout(() => dismiss(id), 4500);
    },
    [dismiss],
  );
  return (
    <Context.Provider value={show}>
      {children}
      <div className="toast-region" role="status" aria-live="polite">
        {toasts.map((t) => (
          <div className={`toast ${t.tone}`} key={t.id}>
            <span className="toast-icon" aria-hidden="true">
              {t.tone === "success" ? <CheckIcon /> : <AlertIcon />}
            </span>
            <span className="toast-message">{t.message}</span>
            <button
              type="button"
              className="icon-button toast-close"
              aria-label="Dismiss notification"
              onClick={() => dismiss(t.id)}
            >
              <CloseIcon />
            </button>
          </div>
        ))}
      </div>
    </Context.Provider>
  );
}

export function useToast() {
  return useContext(Context);
}
