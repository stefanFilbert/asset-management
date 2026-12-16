import { defineConfig } from '@playwright/test'

// Run with `npm run e2e`: it starts infra/docker-compose.e2e.yml, then these servers, then removes the stack.
export default defineConfig({
  testDir: 'e2e',
  fullyParallel: false,
  workers: 1,
  timeout: 60_000, // the first test also pays Vite's cold compile
  reporter: 'list',
  use: { baseURL: 'http://localhost:25173', trace: 'retain-on-failure', locale: 'en-US' },
  webServer: [
    {
      command: './mvnw -q -B spring-boot:run',
      cwd: '../backend',
      url: 'http://localhost:28080/actuator/health',
      timeout: 240_000,
      env: {
        SERVER_PORT: '28080',
        DB_URL: 'jdbc:postgresql://localhost:25432/assethub',
        OIDC_ISSUER_URI: 'http://localhost:25173/auth/realms/assethub',
        OIDC_JWK_SET_URI: 'http://localhost:28180/auth/realms/assethub/protocol/openid-connect/certs',
        ASSETHUB_URL: 'http://localhost:25173',
        SMTP_PORT: '21025',
      },
    },
    {
      command: 'npx vite --port 25173 --strictPort',
      url: 'http://localhost:25173',
      env: { API_PROXY: 'http://localhost:28080', AUTH_PROXY: 'http://localhost:28180' },
    },
  ],
})
