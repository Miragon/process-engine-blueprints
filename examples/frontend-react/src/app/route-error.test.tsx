import userEvent from "@testing-library/user-event";
import {
  createMemoryHistory,
  createRootRoute,
  createRoute,
  createRouter,
  Outlet,
  RouterProvider,
} from "@tanstack/react-router";
import { describe, expect, it, vi } from "vitest";
import { de } from "@/shared/i18n";
import { renderWithProviders, screen } from "@/shared/testing";
import { RouteError } from "./route-error";

function Broken(): never {
  throw new Error("planted render error");
}

function routerWithBrokenPage() {
  const root = createRootRoute({ component: Outlet });
  const home = createRoute({ getParentRoute: () => root, path: "/", component: () => null });
  const broken = createRoute({ getParentRoute: () => root, path: "/broken", component: Broken });
  return createRouter({
    routeTree: root.addChildren([home, broken]),
    history: createMemoryHistory({ initialEntries: ["/broken"] }),
    defaultErrorComponent: RouteError,
  });
}

describe("route error", () => {
  it("shows the route error page when a page throws while rendering", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    renderWithProviders(<RouterProvider router={routerWithBrokenPage()} />);

    expect(await screen.findByRole("heading", { name: de.routeError.title })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: de.routeError.reload })).toBeInTheDocument();
  });

  it("leads back to the overview", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    const router = routerWithBrokenPage();
    renderWithProviders(<RouterProvider router={router} />);

    await userEvent.click(await screen.findByRole("button", { name: de.routeError.home }));

    expect(router.state.location.pathname).toBe("/");
  });
});
