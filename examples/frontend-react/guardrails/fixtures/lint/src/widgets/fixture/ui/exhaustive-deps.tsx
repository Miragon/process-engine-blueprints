import { useEffect } from "react";

export function MissingDependency({ id, onLoad }: { id: string; onLoad: (id: string) => void }) {
  useEffect(() => {
    onLoad(id);
  }, []);
  return null;
}
