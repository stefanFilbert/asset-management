package com.assethub.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.assethub.support.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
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
class AssetRegisterTest {

	@Autowired MockMvc mvc;

	@Autowired DSLContext dsl;

	/** Unique per test, so other test classes' assets in the shared database do not interfere. */
	private String run;

	private long laptops;

	private long gaming;

	private long chairs;

	private long site;

	private long room;

	@BeforeEach
	void seed() throws Exception {
		run = "R" + System.nanoTime() % 1_000_000_000L;
		laptops = id("/api/v1/categories", "{\"group\":\"IT\",\"fields\":{\"code\":\"L%1$s\",\"name\":\"Laptops %1$s\",\"tagPrefix\":\"L%1$s\",\"depreciation\":{}}}".formatted(run));
		gaming = id("/api/v1/categories", "{\"group\":\"IT\",\"fields\":{\"code\":\"G%1$s\",\"name\":\"Gaming %1$s\",\"parentId\":%2$d,\"tagPrefix\":\"G%1$s\",\"depreciation\":{}}}".formatted(run, laptops));
		chairs = id("/api/v1/categories", "{\"group\":\"COMPANY\",\"fields\":{\"code\":\"C%1$s\",\"name\":\"Chairs %1$s\",\"tagPrefix\":\"C%1$s\",\"depreciation\":{}}}".formatted(run));
		site = id("/api/v1/locations", "{\"kind\":\"SITE\",\"name\":\"Site %s\"}".formatted(run));
		long floor = id("/api/v1/locations", "{\"kind\":\"FLOOR\",\"parentId\":%d,\"name\":\"F1\"}".formatted(site));
		room = id("/api/v1/locations", "{\"kind\":\"ROOM\",\"parentId\":%d,\"name\":\"R101\"}".formatted(floor));

		asset(laptops, "Alpha " + run, "\"serial\":\"SN-%s-1\",\"locationId\":%d,\"purchaseCost\":100".formatted(run, room));
		asset(gaming, "Bravo " + run, "\"hostname\":\"host-%s\"".formatted(run));
		asset(laptops, "Charlie " + run, "\"draft\":true");
		asset(chairs, "=cmd|' /C calc'!A0 " + run, "\"locationId\":%d,\"purchaseCost\":50".formatted(site));
	}

	@Test
	void filtersIncludeSubCategoriesAndInnerLocations() throws Exception {
		list("admin", "categoryId=" + laptops).andExpect(jsonPath("$.total").value(3));
		list("admin", "categoryId=" + gaming).andExpect(jsonPath("$.total").value(1));
		list("admin", "q=" + run + "&locationId=" + site).andExpect(jsonPath("$.total").value(2));
		list("admin", "q=" + run + "&status=DRAFT&status=AVAILABLE&group=IT").andExpect(jsonPath("$.total").value(3));
		list("admin", "q=" + run + "&status=DRAFT").andExpect(jsonPath("$.items[0].name").value("Charlie " + run));
	}

	@Test
	void searchesTagNameSerialAndHostname() throws Exception {
		list("admin", "q=sn-" + run).andExpect(jsonPath("$.items[0].name").value("Alpha " + run));
		list("admin", "q=HOST-" + run).andExpect(jsonPath("$.items[0].name").value("Bravo " + run));
		list("admin", "q=G" + run + "-0000").andExpect(jsonPath("$.total").value(1));

		// and the holder's name
		long holder = ((Number) dsl.fetchValue("INSERT INTO employee (name, email) VALUES (?, ?) RETURNING id",
				"Holder Wijaya " + run, run + "@example.com")).longValue();
		dsl.execute("UPDATE asset SET holder_employee_id = ? WHERE name = ?", holder, "Bravo " + run);
		list("admin", "q=wijaya " + run).andExpect(jsonPath("$.total").value(1))
			.andExpect(jsonPath("$.items[0].holderName").value("Holder Wijaya " + run));
	}

	@Test
	void sortsAndPages() throws Exception {
		list("admin", "q=" + run + "&sort=name,desc&size=2&page=1")
			.andExpect(jsonPath("$.total").value(4))
			.andExpect(jsonPath("$.items.length()").value(2))
			.andExpect(jsonPath("$.items[0].name").value("Alpha " + run));   // Charlie, Bravo | Alpha, =cmd…
		list("admin", "sort=purchaseCost,asc").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_SORT"));
		list("admin", "size=1000").andExpect(status().isBadRequest());
	}

	@Test
	void listAndCountsStayInScope() throws Exception {
		list("it-asset-manager", "q=" + run).andExpect(jsonPath("$.total").value(3));
		mvc.perform(get("/api/v1/assets/counts?q=" + run + "&group=IT").with(user("it-asset-manager")))
			.andExpect(jsonPath("$.all").value(3)).andExpect(jsonPath("$.company").value(0));
		mvc.perform(get("/api/v1/assets/counts?q=" + run).with(user("finance")))
			.andExpect(jsonPath("$.all").value(4)).andExpect(jsonPath("$.it").value(3)).andExpect(jsonPath("$.company").value(1));
		list("employee", "q=" + run).andExpect(jsonPath("$.total").value(0));
	}

	@Test
	void exportsCsvWithScopeCostRulesAndNoFormulas() throws Exception {
		dsl.execute("INSERT INTO role_permission (role, permission, scope) VALUES ('store-keeper', 'ASSET_VIEW', 'IT'), ('store-keeper', 'ASSET_EDIT', 'IT') ON CONFLICT DO NOTHING");
		var admin = export("admin", "q=" + run + "&sort=name,asc");
		assertThat(admin).startsWith("﻿\"Tag\",").contains("\"'=cmd|' /C calc'!A0 " + run + "\"").contains("\"100.00\"");
		assertThat(admin.lines()).hasSize(5);
		var keeper = export("store-keeper", "q=" + run);
		assertThat(keeper.lines()).hasSize(4);
		assertThat(keeper).doesNotContain("100.00").doesNotContain("calc");
	}

	@Test
	void listHidesCostWithoutPermission() throws Exception {
		dsl.execute("INSERT INTO role_permission (role, permission, scope) VALUES ('store-keeper', 'ASSET_VIEW', 'IT'), ('store-keeper', 'ASSET_EDIT', 'IT') ON CONFLICT DO NOTHING");
		list("store-keeper", "q=Alpha " + run).andExpect(jsonPath("$.items[0].name").value("Alpha " + run))
			.andExpect(jsonPath("$.items[0].purchaseCost").doesNotExist());
		list("finance", "q=Alpha " + run).andExpect(jsonPath("$.items[0].purchaseCost").value(100));
	}

	private ResultActions list(String role, String query) throws Exception {
		return mvc.perform(get("/api/v1/assets?" + query).with(user(role)));
	}

	private String export(String role, String query) throws Exception {
		return mvc.perform(get("/api/v1/assets/export?" + query).with(user(role)))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
	}

	private void asset(long categoryId, String name, String extra) throws Exception {
		mvc.perform(post("/api/v1/assets").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"categoryId\":%d,\"name\":%s,\"condition\":\"GOOD\",%s}".formatted(categoryId, quote(name), extra)))
			.andExpect(status().isCreated());
	}

	private static String quote(String s) {
		return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
	}

	private long id(String url, String body) throws Exception {
		var r = mvc.perform(post(url).with(user("admin")).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated());
		return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static RequestPostProcessor user(String role) {
		return jwt().jwt(j -> j.claim("preferred_username", role).claim("realm_access", Map.of("roles", List.of(role))));
	}

}
