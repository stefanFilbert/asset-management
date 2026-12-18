package com.assethub.label;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import com.assethub.support.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.apache.pdfbox.Loader;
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
class LabelControllerTest {

	@Autowired MockMvc mvc;

	@Test
	void printsLabelsInScopeOnly() throws Exception {
		var run = "Q" + System.nanoTime() % 1_000_000_000L;
		var it = tag(run, "IT", "I");
		var company = tag(run, "COMPANY", "C");

		var pdf = mvc.perform(post("/api/v1/labels").with(user("it-asset-manager")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"tags\":[\"%s\"]}".formatted(it)))
			.andExpect(status().isOk())
			.andExpect(content().contentType(MediaType.APPLICATION_PDF))
			.andReturn().getResponse().getContentAsByteArray();
		try (var doc = Loader.loadPDF(pdf)) {
			assertThat(doc.getNumberOfPages()).isOne();
		}
		mvc.perform(get("/api/v1/assets/" + it + "/history").with(user("it-asset-manager")))
			.andExpect(jsonPath("$.items[0].action").value("PRINT"));
		mvc.perform(post("/api/v1/labels").with(user("it-asset-manager")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"tags\":[\"%s\",\"%s\"]}".formatted(it, company)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("Assets not found: " + company));
		mvc.perform(post("/api/v1/labels").with(user("finance")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"tags\":[\"%s\"]}".formatted(it)))
			.andExpect(status().isForbidden());
		mvc.perform(post("/api/v1/labels").with(user("admin")).contentType(MediaType.APPLICATION_JSON).content("{\"tags\":[]}"))
			.andExpect(status().isBadRequest());

		mvc.perform(get("/api/v1/labels/" + it + "/qr").with(user("finance")))
			.andExpect(status().isOk())
			.andExpect(content().string(org.hamcrest.Matchers.startsWith("<svg")));
		mvc.perform(get("/api/v1/labels/" + it + "/qr").with(user("employee"))).andExpect(status().isNotFound());
	}

	private String tag(String run, String group, String letter) throws Exception {
		var category = mvc.perform(post("/api/v1/categories").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"group\":\"%s\",\"fields\":{\"code\":\"%s%s\",\"name\":\"%s\",\"tagPrefix\":\"%s%s\",\"depreciation\":{}}}"
					.formatted(group, letter, run, run, letter, run)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		var asset = mvc.perform(post("/api/v1/assets").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"categoryId\":%d,\"name\":\"Thing\",\"condition\":\"GOOD\"}".formatted(((Number) JsonPath.read(category, "$.id")).longValue())))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(asset, "$.tag");
	}

	private static RequestPostProcessor user(String role) {
		return jwt().jwt(j -> j.claim("preferred_username", role).claim("realm_access", Map.of("roles", List.of(role))));
	}

}
