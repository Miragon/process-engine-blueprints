import { defineConfig, loadEnv } from "vite";
import { tanstackRouter } from "@tanstack/router-plugin/vite";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";

export default defineConfig(({ mode }) => {
  const backendUrl = loadEnv(mode, process.cwd(), "").BACKEND_URL ?? "http://localhost:8081";
  return {
    plugins: [
      tanstackRouter({
        target: "react",
        routesDirectory: "src/app/routes",
        generatedRouteTree: "src/app/route-tree.gen.ts",
        autoCodeSplitting: true,
      }),
      react(),
      tailwindcss(),
    ],
    resolve: { alias: { "@": "/src" } },
    server: {
      port: 5173,
      proxy: {
        "/api": backendUrl,
        "/v3/api-docs": backendUrl,
      },
    },
  };
});
