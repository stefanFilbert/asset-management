package com.assethub.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class PermissionControllerTest {

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;

	@Test
	void adminSeesTheWholeMatrix() throws Exception {
		mvc.perform(get("/api/v1/permissions").with(as("admin")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.roles.length()").value(7))
			.andExpect(jsonPath("$.grants[?(@.role == 'employee' && @.permission == 'ASSET_VIEW')].scope").value("OWN"));
	}

	@Test
	void replacesARolesGrantsAndAuditLogsIt() throws Exception {
		try {
			replaceAuditorGrants();
		}
		finally { // other test classes share the database and expect the default matrix
			mvc.perform(put("/api/v1/permissions/auditor").with(as("admin")).contentType(MediaType.APPLICATION_JSON)
					.content("[{\"permission\":\"OPNAME_SCAN\",\"scope\":\"ALL\"}]"))
				.andExpect(status().isOk());
		}
	}

	private void replaceAuditorGrants() throws Exception {
		mvc.perform(put("/api/v1/permissions/auditor").with(as("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("""
						[{"permission":"OPNAME_SCAN","scope":"IT"},{"permission":"OPNAME_SCAN","scope":"IT"},
						 {"permission":"ASSET_VIEW","scope":"ALL"}]"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2)); // duplicate dropped

		assertThat(jdbc.queryForList("SELECT permission || ':' || scope FROM role_permission WHERE role = 'auditor'", String.class))
			.containsExactlyInAnyOrder("OPNAME_SCAN:IT", "ASSET_VIEW:ALL");
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM audit_log WHERE action = 'PERMISSION_CHANGE' AND entity_id = 'auditor'", Long.class))
			.isEqualTo(1);
	}

	@Test
	void adminCannotLoseThePermissionManagePermission() throws Exception {
		mvc.perform(put("/api/v1/permissions/admin").with(as("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("[{\"permission\":\"ASSET_VIEW\",\"scope\":\"ALL\"}]"))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.code").value("ADMIN_LOCKOUT"));
	}

	@Test
	void rejectsUnknownRoleAndUnknownPermission() throws Exception {
		mvc.perform(put("/api/v1/permissions/nobody").with(as("admin")).contentType(MediaType.APPLICATION_JSON).content("[]"))
			.andExpect(status().isNotFound());
		mvc.perform(put("/api/v1/permissions/finance").with(as("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("[{\"permission\":\"FLY\",\"scope\":\"ALL\"}]"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void othersAreForbidden() throws Exception {
		mvc.perform(get("/api/v1/permissions").with(as("finance"))).andExpect(status().isForbidden());
	}

	private static RequestPostProcessor as(String role) {
		return jwt().jwt(j -> j.claim("realm_access", Map.of("roles", List.of(role))));
	}

}
