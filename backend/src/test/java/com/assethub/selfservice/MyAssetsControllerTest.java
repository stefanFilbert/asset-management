package com.assethub.selfservice;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.assethub.support.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class MyAssetsControllerTest {

	private static final AtomicInteger SEQ = new AtomicInteger();

	@MockitoBean JavaMailSender mail;

	@Autowired MockMvc mvc;

	@Test
	void anEmployeeSeesWhatTheyHoldWithWaitingBastsFirst() throws Exception {
		var email = "mine-" + SEQ.incrementAndGet() + "@example.com";
		long me = employee(email);
		var recorded = asset(false);
		var waiting = asset(null);
		var returned = asset(null);
		checkOut(recorded, me);
		checkOut(waiting, me);
		long back = checkOut(returned, me);
		mvc.perform(post("/api/v1/assignments/" + back + "/check-in").with(staff("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"target\":\"AVAILABLE\",\"condition\":\"GOOD\"}"))
			.andExpect(status().isOk());

		mvc.perform(get("/api/v1/me/assets").with(employee(email, "employee")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].assetTag").value(waiting))
			.andExpect(jsonPath("$[0].bastStatus").value("WAITING"))
			.andExpect(jsonPath("$[0].bastNumber").value(Matchers.startsWith("BAST/IT/")))
			.andExpect(jsonPath("$[0].categoryName").value(Matchers.startsWith("Mine ")))
			.andExpect(jsonPath("$[0].type").value("PERMANENT"))
			.andExpect(jsonPath("$[0].since").isNotEmpty())
			.andExpect(jsonPath("$[1].assetTag").value(recorded))
			.andExpect(jsonPath("$[1].bastStatus").value("RECORDED"));

		// The holder of any role sees their own; someone with no employee record holds nothing.
		mvc.perform(get("/api/v1/me/assets").with(employee(email, "finance"))).andExpect(jsonPath("$.length()").value(2));
		mvc.perform(get("/api/v1/me/assets").with(employee("nobody-" + SEQ.incrementAndGet() + "@example.com", "employee")))
			.andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(get("/api/v1/me/assets")).andExpect(status().isUnauthorized());
	}

	private long checkOut(String tag, long employeeId) throws Exception {
		return id(mvc.perform(post("/api/v1/assignments").with(staff("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"assetTag\":\"%s\",\"employeeId\":%d,\"type\":\"PERMANENT\",\"condition\":\"GOOD\"}".formatted(tag, employeeId)))
			.andExpect(status().isCreated()));
	}

	private String asset(Boolean bastRequired) throws Exception {
		int n = SEQ.incrementAndGet();
		long category = id(mvc.perform(post("/api/v1/categories").with(staff("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"group\":\"IT\",\"fields\":{\"code\":\"M%d\",\"name\":\"Mine %d\",\"tagPrefix\":\"M%d\",\"depreciation\":{},\"bastRequired\":%s}}"
					.formatted(n, n, n, bastRequired))).andExpect(status().isCreated()));
		var json = mvc.perform(post("/api/v1/assets").with(staff("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"categoryId\":%d,\"name\":\"Laptop %d\",\"condition\":\"GOOD\"}".formatted(category, n)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(json, "$.tag");
	}

	private long employee(String email) throws Exception {
		return id(mvc.perform(post("/api/v1/employees").with(staff("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Mine %d\",\"email\":\"%s\",\"status\":\"ACTIVE\"}".formatted(SEQ.incrementAndGet(), email)))
			.andExpect(status().isCreated()));
	}

	private static long id(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static RequestPostProcessor employee(String email, String role) {
		return jwt().jwt(j -> j.subject("sub-" + email).claim("preferred_username", email).claim("email", email)
			.claim("email_verified", true).claim("realm_access", Map.of("roles", List.of(role))));
	}

	private static RequestPostProcessor staff(String role) {
		return jwt().jwt(j -> j.claim("preferred_username", role).claim("realm_access", Map.of("roles", List.of(role))));
	}

}
