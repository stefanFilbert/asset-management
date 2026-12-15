package com.assethub.organisation;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import com.assethub.support.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class EmployeeControllerTest {

	@Autowired MockMvc mvc;

	@Test
	void createsSearchesAndUpdates() throws Exception {
		var created = mvc.perform(post("/api/v1/employees").with(as("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Siti Rahma\",\"email\":\"siti.rahma@example.com\",\"status\":\"ACTIVE\"}"))
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
		int id = JsonPath.read(created, "$.id");

		mvc.perform(get("/api/v1/employees").param("q", "rahma").with(as("it-asset-manager")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.items[0].email").value("siti.rahma@example.com"));

		mvc.perform(put("/api/v1/employees/" + id).with(as("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Siti Rahma\",\"email\":\"siti.rahma@example.com\",\"status\":\"LEFT\",\"lastDay\":\"2026-12-31\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("LEFT"));
	}

	@Test
	void emailIsUniqueIgnoringCaseAndValidated() throws Exception {
		var body = "{\"name\":\"Andi\",\"email\":\"%s\",\"status\":\"ACTIVE\"}";
		mvc.perform(post("/api/v1/employees").with(as("admin")).contentType(MediaType.APPLICATION_JSON).content(body.formatted("andi@example.com")))
			.andExpect(status().isCreated());
		mvc.perform(post("/api/v1/employees").with(as("admin")).contentType(MediaType.APPLICATION_JSON).content(body.formatted("ANDI@example.com")))
			.andExpect(status().isConflict());
		mvc.perform(post("/api/v1/employees").with(as("admin")).contentType(MediaType.APPLICATION_JSON).content(body.formatted("not-an-email")))
			.andExpect(status().isBadRequest());
	}

	@Test
	void employeesCannotListEmployees() throws Exception {
		mvc.perform(get("/api/v1/employees").with(as("employee"))).andExpect(status().isForbidden());
	}

	private static RequestPostProcessor as(String role) {
		return jwt().jwt(j -> j.claim("realm_access", Map.of("roles", List.of(role))));
	}

}
