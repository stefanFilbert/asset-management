package com.assethub.category;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.web.ErrorResponseException;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class CategoryFieldsTest {

	@Autowired MockMvc mvc;
	@Autowired CategoryApi categoryApi;

	@Test
	void childSeesParentFieldsFirstAndValidatorUsesThem() throws Exception {
		long computers = category("CMP", "Computers", null, "AST-CMP");
		long laptops = category("CMP-L", "Laptops", computers, "AST-CMPL");
		fields(computers, "[{\"key\":\"ram\",\"label\":\"RAM\",\"type\":\"DROPDOWN\",\"required\":true,\"options\":[\"16 GB\",\"32 GB\"]}]")
			.andExpect(status().isOk());
		fields(laptops, "[{\"key\":\"screen_inch\",\"label\":\"Screen\",\"type\":\"NUMBER\",\"required\":false}]")
			.andExpect(status().isOk());

		mvc.perform(get("/api/v1/categories/" + laptops).with(as("employee")))
			.andExpect(jsonPath("$.fields[0].key").value("ram"))
			.andExpect(jsonPath("$.fields[1].key").value("screen_inch"));

		assertThat(categoryApi.validateCustomFields(laptops, Map.of("ram", "16 GB", "screen_inch", "14"))).containsKey("screen_inch");
		assertThatThrownBy(() -> categoryApi.validateCustomFields(laptops, Map.of("screen_inch", "14")))
			.isInstanceOfSatisfying(ErrorResponseException.class,
					e -> assertThat(e.getBody().getProperties()).containsEntry("errors", Map.of("ram", "REQUIRED")));
	}

	@Test
	void keysCannotClashAcrossTheTree() throws Exception {
		long parent = category("VEHI", "Vehicles", null, "AST-VEHI");
		long child = category("VEHI-C", "Cars", parent, "AST-VEHIC");
		fields(child, "[{\"key\":\"plate\",\"label\":\"Plate\",\"type\":\"TEXT\",\"required\":true}]").andExpect(status().isOk());
		fields(parent, "[{\"key\":\"plate\",\"label\":\"Plate\",\"type\":\"TEXT\",\"required\":true}]")
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("KEY_IN_USE"));
	}

	@Test
	void validatesDefinitions() throws Exception {
		long id = category("PRN", "Printers", null, "AST-PRN");
		fields(id, "[{\"key\":\"a\",\"label\":\"A\",\"type\":\"TEXT\"},{\"key\":\"a\",\"label\":\"A2\",\"type\":\"TEXT\"}]")
			.andExpect(jsonPath("$.code").value("DUPLICATE_KEY"));
		fields(id, "[{\"key\":\"color\",\"label\":\"Color\",\"type\":\"DROPDOWN\",\"options\":[]}]")
			.andExpect(jsonPath("$.code").value("INVALID_OPTIONS"));
		fields(id, "[{\"key\":\"Bad Key\",\"label\":\"X\",\"type\":\"TEXT\"}]").andExpect(status().isBadRequest());
		mvc.perform(put("/api/v1/categories/" + id + "/fields").with(as("ga-asset-manager")).contentType(MediaType.APPLICATION_JSON)
				.content("[]"))
			.andExpect(status().isForbidden());
	}

	private long category(String code, String name, Long parentId, String prefix) throws Exception {
		var result = mvc.perform(post("/api/v1/categories").with(as("admin")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"group\":\"IT\",\"fields\":{\"code\":\"%s\",\"name\":\"%s\",\"parentId\":%s,\"tagPrefix\":\"%s\",\"depreciation\":{}}}"
				.formatted(code, name, parentId, prefix)));
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private ResultActions fields(long id, String json) throws Exception {
		return mvc.perform(put("/api/v1/categories/" + id + "/fields").with(as("it-asset-manager"))
			.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private static RequestPostProcessor as(String role) {
		return jwt().jwt(j -> j.claim("realm_access", Map.of("roles", List.of(role))));
	}

}
