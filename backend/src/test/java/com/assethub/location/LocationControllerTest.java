package com.assethub.location;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class LocationControllerTest {

	@Autowired MockMvc mvc;

	@Test
	void buildsSiteFloorRoomAndEnforcesKinds() throws Exception {
		long site = id(create(null, "SITE", "Jakarta HQ").andExpect(status().isCreated()));
		long floor = id(create(site, "FLOOR", "Lantai 3").andExpect(status().isCreated()));
		create(floor, "ROOM", "R. Server").andExpect(status().isCreated());

		create(site, "ROOM", "Wrong").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PARENT"));
		create(site, "SITE", "Wrong").andExpect(status().isBadRequest());
		create(null, "FLOOR", "Wrong").andExpect(status().isBadRequest());
	}

	@Test
	void deactivatesBottomUpOnly() throws Exception {
		long site = id(create(null, "SITE", "Surabaya"));
		long floor = id(create(site, "FLOOR", "Lantai 1"));

		update(site, "Surabaya", false).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HAS_ACTIVE_CHILDREN"));
		update(floor, "Lantai 1", false).andExpect(status().isOk());
		update(site, "Surabaya", false).andExpect(status().isOk());
		update(floor, "Lantai 1", true).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PARENT_INACTIVE"));
		create(site, "FLOOR", "Lantai 2").andExpect(status().isBadRequest());

		mvc.perform(get("/api/v1/locations").with(as("employee")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.name == 'Surabaya')]").isEmpty());
	}

	@Test
	void rejectsDuplicateNameUnderSameParentIgnoringCase() throws Exception {
		create(null, "SITE", "Bandung").andExpect(status().isCreated());
		create(null, "SITE", "bandung").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("DUPLICATE"))
			.andExpect(jsonPath("$.constraint").value("location_name_unique"));
	}

	@Test
	void changesNeedLocationManage() throws Exception {
		mvc.perform(post("/api/v1/locations").with(as("finance")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"kind\":\"SITE\",\"name\":\"X\"}"))
			.andExpect(status().isForbidden());
	}

	private ResultActions create(Long parentId, String kind, String name) throws Exception {
		var body = parentId == null ? "{\"kind\":\"%s\",\"name\":\"%s\"}".formatted(kind, name)
				: "{\"parentId\":%d,\"kind\":\"%s\",\"name\":\"%s\"}".formatted(parentId, kind, name);
		return mvc.perform(post("/api/v1/locations").with(as("ga-asset-manager")).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions update(long id, String name, boolean active) throws Exception {
		return mvc.perform(put("/api/v1/locations/" + id).with(as("ga-asset-manager")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"%s\",\"active\":%s}".formatted(name, active)));
	}

	private static long id(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static RequestPostProcessor as(String role) {
		return jwt().jwt(j -> j.claim("realm_access", Map.of("roles", List.of(role))));
	}

}
