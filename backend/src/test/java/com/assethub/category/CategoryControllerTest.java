package com.assethub.category;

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
class CategoryControllerTest {

	@Autowired MockMvc mvc;

	@Test
	void childInheritsDepreciationAndBastFromParent() throws Exception {
		long laptops = id(create("it-asset-manager", "IT", "LPT", "Laptops", null, "AST-LPT",
				"{\"method\":\"STRAIGHT_LINE\",\"taxGroup\":1}", true).andExpect(status().isCreated()));
		long gaming = id(create("it-asset-manager", "IT", "LPT-G", "Gaming laptops", laptops, "AST-LPTG", "{}", null));

		mvc.perform(get("/api/v1/categories/" + gaming).with(as("employee")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.effectiveDepreciation.method").value("STRAIGHT_LINE"))
			.andExpect(jsonPath("$.effectiveUsefulLifeMonths").value(48))
			.andExpect(jsonPath("$.effectiveBastRequired").value(true));
	}

	@Test
	void managersStayInTheirGroup() throws Exception {
		create("it-asset-manager", "COMPANY", "CAR", "Cars", null, "AST-CAR", "{}", null)
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("OUT_OF_SCOPE"));
		long furniture = id(create("ga-asset-manager", "COMPANY", "FUR", "Furniture", null, "AST-FUR", "{}", null));
		create("ga-asset-manager", "COMPANY", "X", "X", null, "AST-X", "{}", null).andExpect(status().isCreated());
		// A company category cannot sit under an IT one
		long monitors = id(create("admin", "IT", "MON", "Monitors", null, "AST-MON", "{}", null));
		create("admin", "COMPANY", "DESK", "Desks", monitors, "AST-DESK", "{}", null)
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PARENT"));
		create("admin", "COMPANY", "DESK", "Desks", furniture, "AST-DESK", "{}", null).andExpect(status().isCreated());
	}

	@Test
	void bastSignatureIsRequiredUnlessACategoryTurnsItOff() throws Exception {
		long tools = id(create("admin", "COMPANY", "TLS", "Tools", null, "AST-TLS", "{}", null));
		long pens = id(create("admin", "COMPANY", "PEN", "Pens", tools, "AST-PEN", "{}", false));
		mvc.perform(get("/api/v1/categories/" + tools).with(as("admin"))).andExpect(jsonPath("$.effectiveBastRequired").value(true));
		mvc.perform(get("/api/v1/categories/" + pens).with(as("admin"))).andExpect(jsonPath("$.effectiveBastRequired").value(false));
	}

	@Test
	void financeEditsOnlyDepreciation() throws Exception {
		long id = id(create("admin", "COMPANY", "VEH", "Vehicles", null, "AST-VEH", "{}", null));

		mvc.perform(put("/api/v1/categories/" + id + "/depreciation").with(as("finance")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"method\":\"DECLINING_BALANCE\",\"taxGroup\":2}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.depreciation.method").value("DECLINING_BALANCE"));
		mvc.perform(put("/api/v1/categories/" + id).with(as("finance")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"fields\":%s}".formatted(fields("VEH", "Renamed", null, "AST-VEH", "{}", null))))
			.andExpect(status().isForbidden());
	}

	@Test
	void validatesDepreciationAndTagPrefix() throws Exception {
		create("admin", "IT", "PH", "Phones", null, "AST-PH", "{\"method\":\"STRAIGHT_LINE\",\"taxGroup\":1,\"usefulLifeMonths\":36}", null)
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DEPRECIATION"));
		create("admin", "IT", "PH", "Phones", null, "ast ph", "{}", null).andExpect(status().isBadRequest());
		create("admin", "IT", "PH", "Phones", null, "AST-PH", "{}", null).andExpect(status().isCreated());
		create("admin", "IT", "PH2", "Phones 2", null, "AST-PH", "{}", null)
			.andExpect(status().isConflict()).andExpect(jsonPath("$.constraint").value("category_tag_prefix_unique"));
	}

	@Test
	void deactivatesBottomUp() throws Exception {
		long parent = id(create("admin", "IT", "NET", "Network", null, "AST-NET", "{}", null));
		long child = id(create("admin", "IT", "SW", "Switches", parent, "AST-SW", "{}", null));
		update(parent, fields("NET", "Network", null, "AST-NET", "{}", null), false)
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HAS_ACTIVE_CHILDREN"));
		update(child, fields("SW", "Switches", parent, "AST-SW", "{}", null), false).andExpect(status().isOk());
		update(parent, fields("NET", "Network", null, "AST-NET", "{}", null), false).andExpect(status().isOk());
	}

	private ResultActions create(String role, String group, String code, String name, Long parentId, String prefix,
			String depreciation, Boolean bast) throws Exception {
		return mvc.perform(post("/api/v1/categories").with(as(role)).contentType(MediaType.APPLICATION_JSON)
			.content("{\"group\":\"%s\",\"fields\":%s}".formatted(group, fields(code, name, parentId, prefix, depreciation, bast))));
	}

	private ResultActions update(long id, String fields, boolean active) throws Exception {
		return mvc.perform(put("/api/v1/categories/" + id).with(as("admin")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"fields\":%s,\"active\":%s}".formatted(fields, active)));
	}

	private static String fields(String code, String name, Long parentId, String prefix, String depreciation, Boolean bast) {
		return "{\"code\":\"%s\",\"name\":\"%s\",\"parentId\":%s,\"tagPrefix\":\"%s\",\"depreciation\":%s,\"bastRequired\":%s}"
			.formatted(code, name, parentId, prefix, depreciation, bast);
	}

	private static long id(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static RequestPostProcessor as(String role) {
		return jwt().jwt(j -> j.claim("realm_access", Map.of("roles", List.of(role))));
	}

}
