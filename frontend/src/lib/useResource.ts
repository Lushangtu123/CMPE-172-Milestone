import { useEffect, useState } from "react";
import { api } from "./api";

/**
 * Fetch `url` and refetch when it changes. With `keepPrevious`, the last result
 * stays visible while the next one loads (e.g. while filters change).
 */
export function useResource<T>(
  url: string,
  { keepPrevious = false }: { keepPrevious?: boolean } = {},
) {
  const [data, setData] = useState<T>();
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(true);
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError("");
    if (!keepPrevious) setData(undefined);
    api<T>(url, { signal: controller.signal })
      .then((value) => {
        if (!controller.signal.aborted) setData(value);
      })
      .catch((e) => {
        if (!controller.signal.aborted) setError(e.message);
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [url, revision, keepPrevious]);
  return { data, error, loading, reload: () => setRevision((v) => v + 1) };
}
