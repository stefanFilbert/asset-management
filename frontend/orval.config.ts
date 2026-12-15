import { defineConfig } from 'orval'

// Generates typed TanStack Query hooks from the backend OpenAPI document (NFR-MNT-02).
// Run with the API up: npm run api:generate
export default defineConfig({
  assethub: {
    input: process.env.OPENAPI_URL ?? 'http://localhost:8080/api/v1/openapi',
    output: {
      mode: 'tags-split',
      target: 'src/api/generated',
      client: 'react-query',
      httpClient: 'fetch',
      clean: true,
      override: {
        mutator: { path: 'src/api/client.ts', name: 'apiFetch' },
        fetch: { includeHttpResponseReturnType: false },
      },
    },
  },
})
