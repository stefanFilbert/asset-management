import { defineConfig } from 'orval'

// Generates typed TanStack Query hooks from the backend OpenAPI document (NFR-MNT-02).
// The document is written by the backend tests: (cd backend && ./mvnw verify), then npm run api:generate
export default defineConfig({
  assethub: {
    input: process.env.OPENAPI_URL ?? '../backend/target/openapi.json',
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
