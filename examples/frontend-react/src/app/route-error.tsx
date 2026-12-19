import { useNavigate } from "@tanstack/react-router";
import { RouteErrorPage } from "@/pages/route-error";

/** The router's default error component: a page that throws while rendering shows the route error page instead. */
export function RouteError() {
  const navigate = useNavigate();
  return (
    <RouteErrorPage
      onReload={() => window.location.reload()}
      onHome={() => void navigate({ to: "/" })}
    />
  );
}
