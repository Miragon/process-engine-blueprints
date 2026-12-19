import * as React from "react";
import { render, renderHook, type RenderOptions } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";

/** Fresh QueryClient per render, retries off, so tests are deterministic and fast. */
function createTestQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: { retry: false, gcTime: 0 },
      mutations: { retry: false },
    },
  });
}

function providersWith(queryClient: QueryClient) {
  return function Providers({ children }: { children: React.ReactNode }) {
    return <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>;
  };
}

export function renderWithProviders(ui: React.ReactElement, options?: RenderOptions) {
  const queryClient = createTestQueryClient();
  return { queryClient, ...render(ui, { wrapper: providersWith(queryClient), ...options }) };
}

/** Renders a hook with the same providers, and returns its QueryClient so a test can watch invalidations. */
export function renderHookWithProviders<Result>(hook: () => Result) {
  const queryClient = createTestQueryClient();
  return { queryClient, ...renderHook(hook, { wrapper: providersWith(queryClient) }) };
}

export * from "@testing-library/react";
