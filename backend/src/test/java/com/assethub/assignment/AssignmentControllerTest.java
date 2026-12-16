package com.assethub.assignment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.assethub.support.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.hamcrest.Matchers;
import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AssignmentControllerTest {

	private static final AtomicInteger SEQ = new AtomicInteger();

	@MockitoBean JavaMailSender mail;

	@Autowired MockMvc mvc;

	@Autowired DSLContext dsl;

	@Test
	void checkOutToAnEmployeeWaitsForTheSignatureAndCheckInReturnsTheAsset() throws Exception {
		var tag = asset("IT");
		long employee = employee("holder-" + SEQ.incrementAndGet() + "@example.com");
		var out = checkOut("it-asset-manager", "{\"assetTag\":\"%s\",\"employeeId\":%d,\"type\":\"PERMANENT\",\"condition\":\"GOOD\",\"accessories\":\"Charger\"}"
				.formatted(tag, employee))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.outStatus").value("WAITING"))
			.andExpect(jsonPath("$.outNumber").value(Matchers.matchesPattern("BAST/IT/\\d{4}/\\d{2}/\\d{4}")))
			.andExpect(jsonPath("$.accessoriesOut").value("Charger"));
		long id = id(out);
		verify(mail).send(any(SimpleMailMessage.class));
		mvc.perform(get("/api/v1/assets/" + tag).with(user("it-asset-manager")))
			.andExpect(jsonPath("$.status").value("IN_USE"))
			.andExpect(jsonPath("$.holderName").value(Matchers.startsWith("Holder")));

		checkOut("it-asset-manager", "{\"assetTag\":\"%s\",\"employeeId\":%d,\"type\":\"PERMANENT\",\"condition\":\"GOOD\"}".formatted(tag, employee))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_AVAILABLE"));
		mvc.perform(post("/api/v1/assets/" + tag + "/status").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"status\":\"MAINTENANCE\",\"reason\":\"x\"}"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
		list("it-asset-manager", "WAITING_SIGNATURE", tag).andExpect(jsonPath("$.items[0].id").value(id));
		list("ga-asset-manager", "ACTIVE", tag).andExpect(jsonPath("$.total").value(0));
		checkIn("ga-asset-manager", id, "AVAILABLE").andExpect(status().isNotFound());
		mvc.perform(post("/api/v1/assignments/" + id + "/resend-link").with(user("it-asset-manager"))).andExpect(status().isNoContent());

		checkIn("it-asset-manager", id, "AVAILABLE")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.outStatus").value("VOID"))
			.andExpect(jsonPath("$.inNumber").value(Matchers.startsWith("BAST/IT/")))
			.andExpect(jsonPath("$.conditionIn").value("FAIR"));
		checkIn("it-asset-manager", id, "AVAILABLE").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_CHECKED_IN"));
		mvc.perform(get("/api/v1/assets/" + tag).with(user("it-asset-manager")))
			.andExpect(jsonPath("$.status").value("AVAILABLE"))
			.andExpect(jsonPath("$.holderName").doesNotExist())
			.andExpect(jsonPath("$.condition").value("FAIR"));
		list("it-asset-manager", "HISTORY", tag).andExpect(jsonPath("$.total").value(1));
		mvc.perform(post("/api/v1/assignments/" + id + "/resend-link").with(user("it-asset-manager"))).andExpect(status().isConflict());
	}

	@Test
	void loansToALocationAreRecordedAtOnceAndShowWhenOverdue() throws Exception {
		var tag = asset("COMPANY");
		long room = location();
		checkOut("ga-asset-manager", "{\"assetTag\":\"%s\",\"type\":\"PERMANENT\",\"condition\":\"GOOD\"}".formatted(tag))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("RECEIVER_REQUIRED"));
		checkOut("ga-asset-manager", "{\"assetTag\":\"%s\",\"locationId\":%d,\"type\":\"LOAN\",\"condition\":\"GOOD\"}".formatted(tag, room))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_DUE_BACK"));
		checkOut("it-asset-manager", "{\"assetTag\":\"%s\",\"locationId\":%d,\"type\":\"LOAN\",\"dueBack\":\"%s\",\"condition\":\"GOOD\"}"
				.formatted(tag, room, LocalDate.now().plusDays(3)))
			.andExpect(status().isNotFound());
		long id = id(checkOut("ga-asset-manager", "{\"assetTag\":\"%s\",\"locationId\":%d,\"type\":\"LOAN\",\"dueBack\":\"%s\",\"condition\":\"GOOD\"}"
				.formatted(tag, room, LocalDate.now().plusDays(3)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.outStatus").value("SIGNED"))
			.andExpect(jsonPath("$.outNumber").value(Matchers.startsWith("BAST/GA/")))
			.andExpect(jsonPath("$.locationId").value(room)));
		verify(mail, never()).send(any(SimpleMailMessage.class));
		list("ga-asset-manager", "DUE_SOON", tag).andExpect(jsonPath("$.total").value(1));
		list("ga-asset-manager", "OVERDUE", tag).andExpect(jsonPath("$.total").value(0));

		dsl.execute("UPDATE assignment SET due_back = current_date - 2 WHERE id = ?", id);
		list("ga-asset-manager", "OVERDUE", tag).andExpect(jsonPath("$.items[0].id").value(id));
		mvc.perform(post("/api/v1/assignments/" + id + "/reminder").with(user("ga-asset-manager")))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_EMAIL"));

		checkIn("ga-asset-manager", id, "MAINTENANCE").andExpect(status().isOk());
		mvc.perform(get("/api/v1/assets/" + tag).with(user("ga-asset-manager"))).andExpect(jsonPath("$.status").value("MAINTENANCE"));
	}

	@Test
	void overdueHoldersCanBeReminded() throws Exception {
		var tag = asset("IT");
		var email = "late-" + SEQ.incrementAndGet() + "@example.com";
		long id = id(checkOut("it-asset-manager", "{\"assetTag\":\"%s\",\"employeeId\":%d,\"type\":\"LOAN\",\"dueBack\":\"%s\",\"condition\":\"GOOD\"}"
				.formatted(tag, employee(email), LocalDate.now())).andExpect(status().isCreated()));
		mvc.perform(post("/api/v1/assignments/" + id + "/reminder").with(user("it-asset-manager")))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_OVERDUE"));
		dsl.execute("UPDATE assignment SET due_back = current_date - 1 WHERE id = ?", id);
		clearInvocations(mail);
		mvc.perform(post("/api/v1/assignments/" + id + "/reminder").with(user("it-asset-manager"))).andExpect(status().isNoContent());
		verify(mail).send(any(SimpleMailMessage.class));
		mvc.perform(get("/api/v1/assignments").with(user("employee"))).andExpect(status().isForbidden());
	}

	@Test
	void categoriesWithoutSignatureRecordTheBastAtOnce() throws Exception {
		var tag = asset("IT", false);
		checkOut("it-asset-manager", "{\"assetTag\":\"%s\",\"employeeId\":%d,\"type\":\"PERMANENT\",\"condition\":\"GOOD\"}"
				.formatted(tag, employee("nosign-" + SEQ.incrementAndGet() + "@example.com")))
			.andExpect(status().isCreated()).andExpect(jsonPath("$.outStatus").value("SIGNED"));
		verify(mail, never()).send(any(SimpleMailMessage.class));
	}

	private ResultActions checkOut(String role, String body) throws Exception {
		return mvc.perform(post("/api/v1/assignments").with(user(role)).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions checkIn(String role, long id, String target) throws Exception {
		return mvc.perform(post("/api/v1/assignments/" + id + "/check-in").with(user(role)).contentType(MediaType.APPLICATION_JSON)
			.content("{\"target\":\"%s\",\"condition\":\"FAIR\"}".formatted(target)));
	}

	private ResultActions list(String role, String tab, String tag) throws Exception {
		return mvc.perform(get("/api/v1/assignments").param("tab", tab).param("assetTag", tag).with(user(role))).andExpect(status().isOk());
	}

	private String asset(String group) throws Exception {
		return asset(group, null);
	}

	private String asset(String group, Boolean bastRequired) throws Exception {
		int n = SEQ.incrementAndGet();
		long category = id(mvc.perform(post("/api/v1/categories").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"group\":\"%s\",\"fields\":{\"code\":\"A%d\",\"name\":\"Assign %d\",\"tagPrefix\":\"A%d\",\"depreciation\":{},\"bastRequired\":%s}}"
					.formatted(group, n, n, n, bastRequired))).andExpect(status().isCreated()));
		var json = mvc.perform(post("/api/v1/assets").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"categoryId\":%d,\"name\":\"Laptop\",\"condition\":\"GOOD\"}".formatted(category)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(json, "$.tag");
	}

	private long employee(String email) throws Exception {
		return id(mvc.perform(post("/api/v1/employees").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Holder %d\",\"email\":\"%s\",\"status\":\"ACTIVE\"}".formatted(SEQ.incrementAndGet(), email)))
			.andExpect(status().isCreated()));
	}

	private long location() throws Exception {
		return id(mvc.perform(post("/api/v1/locations").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"kind\":\"SITE\",\"name\":\"Assign site %d\"}".formatted(SEQ.incrementAndGet())))
			.andExpect(status().isCreated()));
	}

	private static long id(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static RequestPostProcessor user(String role) {
		return jwt().jwt(j -> j.claim("preferred_username", role).claim("realm_access", Map.of("roles", List.of(role))));
	}

}
