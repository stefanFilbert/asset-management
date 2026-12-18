package com.assethub.access;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import com.assethub.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class MeControllerTest {

	@Autowired
	MockMvc mvc;

	@Test
	void requiresSignIn() throws Exception {
		mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
	}

	@Test
	void everyResponseCarriesTheRequestId() throws Exception {
		mvc.perform(get("/api/v1/me").header("X-Request-Id", "caddy-4f1c2a9e"))
			.andExpect(header().string("X-Request-Id", "caddy-4f1c2a9e"));
		mvc.perform(get("/api/v1/me").header("X-Request-Id", "bad id\nforged log line"))
			.andExpect(header().string("X-Request-Id", org.hamcrest.Matchers.matchesPattern("[0-9a-f-]{36}")));
	}

	@Test
	void unionsPermissionsOfAllRoles() throws Exception {
		mvc.perform(get("/api/v1/me").with(jwt().jwt(j -> j.subject("u1").claim("name", "Budi")
				.claim("realm_access", Map.of("roles", List.of("it-asset-manager", "employee"))))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("Budi"))
			.andExpect(jsonPath("$.roles.length()").value(2))
			.andExpect(jsonPath("$.permissions.ASSET_VIEW.length()").value(2)) // IT + OWN
			.andExpect(jsonPath("$.permissions.PERMISSION_MANAGE").doesNotExist());
	}

	@Test
	void unknownRoleGetsNoPermissions() throws Exception {
		mvc.perform(get("/api/v1/me").with(jwt().jwt(j -> j.subject("u2"))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.permissions").isEmpty());
	}

}
