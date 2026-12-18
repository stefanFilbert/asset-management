package com.assethub.stockopname;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.assethub.support.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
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
class OpnameControllerTest {

	private static final AtomicInteger SEQ = new AtomicInteger();

	@MockitoBean JavaMailSender mail;

	@Autowired MockMvc mvc;

	@Autowired DSLContext dsl;

	@Test
	void aDraftIsSetUpThenStartedWithTheExpectedSnapshot() throws Exception {
		long site = location(null, "SITE");
		long room = location(site, "FLOOR");
		long other = location(null, "SITE");
		long auditor = employee();
		asset("IT", room);
		asset("IT", room);
		asset("COMPANY", room);

		var body = "{\"name\":\"Q4 IT\",\"periodStart\":\"2026-12-01\",\"periodEnd\":\"2026-12-31\",\"group\":\"IT\",\"locations\":[%s]}";
		save(post("/api/v1/opnames"), "it-asset-manager", body.formatted("{\"locationId\":%d},{\"locationId\":%d}".formatted(site, room)))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("OVERLAPPING_LOCATIONS"));
		save(post("/api/v1/opnames"), "ga-asset-manager", body.formatted("{\"locationId\":%d}".formatted(site)))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("OUT_OF_SCOPE"));
		save(post("/api/v1/opnames"), "it-asset-manager", body.formatted("").replace("\"group\":\"IT\"", "\"group\":null"))
			.andExpect(status().isForbidden());

		long id = id(save(post("/api/v1/opnames"), "it-asset-manager", body.formatted("{\"locationId\":%d}".formatted(site)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("DRAFT"))
			.andExpect(jsonPath("$.locations[0].auditors").isEmpty()));
		mvc.perform(post("/api/v1/opnames/" + id + "/start").with(user("it-asset-manager")))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NO_AUDITOR"));

		save(put("/api/v1/opnames/" + id), "it-asset-manager",
				body.formatted("{\"locationId\":%d,\"auditorIds\":[%d]},{\"locationId\":%d}".formatted(site, auditor, other)))
			.andExpect(status().isOk()).andExpect(jsonPath("$.locations.length()").value(2));
		save(put("/api/v1/opnames/" + id), "it-asset-manager",
				body.formatted("{\"locationId\":%d,\"auditorIds\":[%d]}".formatted(site, auditor)))
			.andExpect(status().isOk());

		mvc.perform(post("/api/v1/opnames/" + id + "/start").with(user("it-asset-manager")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("IN_PROGRESS"))
			.andExpect(jsonPath("$.locations[0].locationId").value(site))
			.andExpect(jsonPath("$.locations[0].auditors[0].id").value(auditor))
			.andExpect(jsonPath("$.locations[0].expected").value(2))   // the COMPANY asset is not in an IT opname
			.andExpect(jsonPath("$.locations[0].verified").value(0));
		save(put("/api/v1/opnames/" + id), "it-asset-manager", body.formatted(""))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_DRAFT"));
		mvc.perform(delete("/api/v1/opnames/" + id).with(user("it-asset-manager"))).andExpect(status().isConflict());

		mvc.perform(get("/api/v1/opnames/" + id).with(user("ga-asset-manager"))).andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/opnames").param("q", "Q4 IT").param("status", "IN_PROGRESS").with(user("it-asset-manager")))
			.andExpect(jsonPath("$.items[?(@.id == %d)].locationCount".formatted(id)).value(1));
		mvc.perform(get("/api/v1/opnames").param("q", "Q4 IT").with(user("ga-asset-manager"))).andExpect(jsonPath("$.total").value(0));
		mvc.perform(get("/api/v1/opnames").with(user("auditor"))).andExpect(status().isForbidden());
	}

	@Test
	void aDraftCanBeDeleted() throws Exception {
		long id = id(save(post("/api/v1/opnames"), "admin",
				"{\"name\":\"All\",\"periodStart\":\"2026-12-01\",\"periodEnd\":\"2026-12-01\",\"locations\":[{\"locationId\":%d}]}"
					.formatted(location(null, "SITE"))).andExpect(status().isCreated()));
		save(put("/api/v1/opnames/" + id), "admin", "{\"name\":\"All\",\"periodStart\":\"2026-12-02\",\"periodEnd\":\"2026-12-01\",\"locations\":[]}")
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PERIOD"));
		mvc.perform(delete("/api/v1/opnames/" + id).with(user("admin"))).andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/opnames/" + id).with(user("admin"))).andExpect(status().isNotFound());
	}

	private ResultActions save(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, String role,
			String body) throws Exception {
		return mvc.perform(request.with(user(role)).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	@Test
	void auditorsSeeTheirLocationsAndTheExpectedAssets() throws Exception {
		var email = "auditor-" + SEQ.incrementAndGet() + "@example.com";
		long me = employee(email);
		long someoneElse = employee();
		long mine = location(null, "SITE");
		long theirs = location(null, "SITE");
		var tag = asset("IT", mine);
		long id = started(me, mine);
		save(put("/api/v1/opnames/" + id), "it-asset-manager", "{}").andExpect(status().isBadRequest());

		mvc.perform(get("/api/v1/me/opnames").with(auditor(email)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.id == %d)].locations[0].locationId".formatted(id)).value((int) mine));
		mvc.perform(get("/api/v1/opnames/%d/locations/%d/expected".formatted(id, mine)).with(auditor(email)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].tag").value(tag))
			.andExpect(jsonPath("$[0].locationName").value(org.hamcrest.Matchers.startsWith("Opname SITE")))
			.andExpect(jsonPath("$[0].lastResult").doesNotExist());

		long other = started(someoneElse, theirs);
		mvc.perform(get("/api/v1/opnames/%d/locations/%d/expected".formatted(other, theirs)).with(auditor(email)))
			.andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/opnames/%d/locations/%d/expected".formatted(other, theirs)).with(user("it-asset-manager")))
			.andExpect(status().isOk());
		mvc.perform(get("/api/v1/me/opnames").with(auditor(email)))
			.andExpect(jsonPath("$[?(@.id == %d)]".formatted(other)).isEmpty());
		mvc.perform(get("/api/v1/me/opnames").with(user("employee"))).andExpect(status().isForbidden());
	}

	@Test
	void scansAreStoredOnceAndCountTowardsProgress() throws Exception {
		var email = "scanner-" + SEQ.incrementAndGet() + "@example.com";
		long me = employee(email);
		long room = location(null, "SITE");
		long elsewhere = location(null, "SITE");
		var found = asset("IT", room);
		var damaged = asset("IT", room);
		asset("IT", room);   // never scanned
		var stray = asset("IT", elsewhere);
		long id = started(me, room);

		var batch = """
				{"scans":[
				 {"clientUuid":"%s","locationId":%d,"tag":"%s","result":"FOUND","scannedAt":"2026-12-10T09:00:00+07:00"},
				 {"clientUuid":"%s","locationId":%d,"tag":"%s","result":"DAMAGED","note":"Cracked","photo":"iVBORw0KGgo=","photoType":"image/png","scannedAt":"2026-12-10T09:01:00+07:00"},
				 {"clientUuid":"%s","locationId":%d,"tag":"%s","result":"FOUND","scannedAt":"2026-12-10T09:02:00+07:00"},
				 {"clientUuid":"%s","locationId":%d,"tag":"NOPE-%d","result":"FOUND","scannedAt":"2026-12-10T09:03:00+07:00"},
				 {"clientUuid":"%s","locationId":%d,"tag":"%s","result":"FOUND","scannedAt":"2026-12-10T09:04:00+07:00"}
				]}""".formatted(UUID.randomUUID(), room, found.toLowerCase(), UUID.randomUUID(), room, damaged,
				UUID.randomUUID(), room, stray, UUID.randomUUID(), room, SEQ.incrementAndGet(),
				UUID.randomUUID(), elsewhere, found);
		for (int i = 0; i < 2; i++) {   // the phone resends when it missed the answer
			mvc.perform(post("/api/v1/opnames/" + id + "/scans").with(auditor(email)).contentType(MediaType.APPLICATION_JSON).content(batch))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.accepted.length()").value(4))
				.andExpect(jsonPath("$.rejected[0].code").value("NOT_FOUND"));
		}
		assertThat(dsl.fetchCount(DSL.table("opname_scan"), DSL.field("opname_id").eq(id))).isEqualTo(4);
		assertThat(dsl.fetchValue("SELECT result FROM opname_scan WHERE opname_id = ? AND tag = ?", id, stray)).isEqualTo("WRONG_LOCATION");
		assertThat(dsl.fetchValue("SELECT result FROM opname_scan WHERE opname_id = ? AND tag LIKE 'NOPE-%'", id)).isEqualTo("NOT_REGISTERED");
		assertThat(dsl.fetchValue("SELECT tag FROM opname_scan WHERE opname_id = ? AND result = 'FOUND'", id)).isEqualTo(found);
		// once each in the audit log too, with who scanned it (SRS §10 criterion 6)
		assertThat(dsl.fetchCount(DSL.table("audit_log"), DSL.field("entity").eq("opname_scan")
			.and(DSL.field("action").eq("CREATE")).and(DSL.field("after ->> 'opnameId'").eq(String.valueOf(id)))
			.and(DSL.field("actor_name").eq(email)))).isEqualTo(4);

		mvc.perform(get("/api/v1/opnames/" + id).with(user("it-asset-manager")))
			.andExpect(jsonPath("$.locations[0].expected").value(3))
			.andExpect(jsonPath("$.locations[0].verified").value(2))
			.andExpect(jsonPath("$.locations[0].mismatches").value(3));
		mvc.perform(get("/api/v1/opnames/%d/locations/%d/expected".formatted(id, room)).with(auditor(email)))
			.andExpect(jsonPath("$[?(@.tag == '%s')].lastResult".formatted(damaged)).value("DAMAGED"));
		mvc.perform(post("/api/v1/opnames/" + id + "/scans").with(auditor(email)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"scans\":[]}"))
			.andExpect(status().isBadRequest());
	}

	@Test
	void mismatchesAreListedAndResolved() throws Exception {
		var email = "resolver-" + SEQ.incrementAndGet() + "@example.com";
		long me = employee(email);
		long room = location(null, "SITE");
		var damaged = asset("IT", room);
		var stray = asset("IT", location(null, "SITE"));
		long id = started(me, room);
		mvc.perform(post("/api/v1/opnames/" + id + "/scans").with(auditor(email)).contentType(MediaType.APPLICATION_JSON).content("""
				{"scans":[
				 {"clientUuid":"%s","locationId":%d,"tag":"%s","result":"DAMAGED","photo":"iVBORw0KGgo=","photoType":"image/png","scannedAt":"2026-12-10T09:00:00+07:00"},
				 {"clientUuid":"%s","locationId":%d,"tag":"%s","result":"FOUND","scannedAt":"2026-12-10T09:01:00+07:00"}
				]}""".formatted(UUID.randomUUID(), room, damaged, UUID.randomUUID(), room, stray)))
			.andExpect(jsonPath("$.accepted.length()").value(2));

		var list = mvc.perform(get("/api/v1/opnames/%d/mismatches".formatted(id)).with(user("it-asset-manager")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(2))
			.andExpect(jsonPath("$.items[0].tag").value(stray))
			.andExpect(jsonPath("$.items[0].result").value("WRONG_LOCATION"))
			.andExpect(jsonPath("$.items[0].expectedLocationName").doesNotExist())
			.andExpect(jsonPath("$.items[1].hasPhoto").value(true))
			.andReturn().getResponse().getContentAsString();
		long strayScan = ((Number) JsonPath.read(list, "$.items[0].scanId")).longValue();
		long damagedScan = ((Number) JsonPath.read(list, "$.items[1].scanId")).longValue();
		mvc.perform(get("/api/v1/opnames/%d/scans/%d/photo".formatted(id, damagedScan)).with(user("it-asset-manager")))
			.andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType("image/png"));

		resolve(id, strayScan, "{\"resolution\":\"UPDATE_LOCATION\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("LOCATION_REQUIRED"));
		resolve(id, strayScan, "{\"resolution\":\"UPDATE_LOCATION\",\"locationId\":%d}".formatted(room)).andExpect(status().isNoContent());
		mvc.perform(get("/api/v1/assets/" + stray).with(user("it-asset-manager"))).andExpect(jsonPath("$.locationId").value(room));
		resolve(id, strayScan, "{\"resolution\":\"REVIEW\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ALREADY_RESOLVED"));
		resolve(id, damagedScan, "{\"resolution\":\"OPEN_WORK_ORDER\",\"note\":\"WO later\"}").andExpect(status().isNoContent());

		mvc.perform(get("/api/v1/opnames/%d/mismatches".formatted(id)).param("openOnly", "true").with(user("it-asset-manager")))
			.andExpect(jsonPath("$.total").value(0));
		mvc.perform(get("/api/v1/opnames/%d/mismatches".formatted(id)).param("locationId", String.valueOf(room)).with(user("it-asset-manager")))
			.andExpect(jsonPath("$.items[1].resolution").value("OPEN_WORK_ORDER"))
			.andExpect(jsonPath("$.items[1].resolutionNote").value("WO later"));
		mvc.perform(get("/api/v1/opnames/" + id).with(user("it-asset-manager"))).andExpect(jsonPath("$.locations[0].mismatches").value(0));
		mvc.perform(get("/api/v1/opnames/%d/mismatches".formatted(id)).with(user("ga-asset-manager"))).andExpect(status().isNotFound());
	}

	@Test
	void closingFixesTheAccuracyAndKeepsTheReport() throws Exception {
		var email = "closer-" + SEQ.incrementAndGet() + "@example.com";
		long me = employee(email);
		long room = location(null, "SITE");
		var tags = new java.util.ArrayList<String>();
		for (int i = 0; i < 4; i++) tags.add(asset("IT", room));
		long id = started(me, room);
		mvc.perform(get("/api/v1/opnames/%d/report".formatted(id)).with(user("it-asset-manager"))).andExpect(status().isNotFound());
		var scans = new StringBuilder();
		for (int i = 0; i < 3; i++) {
			scans.append(i == 0 ? "" : ",").append("{\"clientUuid\":\"%s\",\"locationId\":%d,\"tag\":\"%s\",\"result\":\"%s\",\"scannedAt\":\"2026-12-10T09:00:00+07:00\"}"
				.formatted(UUID.randomUUID(), room, tags.get(i), i == 2 ? "MISSING" : "FOUND"));
		}
		mvc.perform(post("/api/v1/opnames/" + id + "/scans").with(auditor(email)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"scans\":[" + scans + "]}")).andExpect(jsonPath("$.accepted.length()").value(3));

		mvc.perform(post("/api/v1/opnames/%d/close".formatted(id)).with(user("it-asset-manager")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CLOSED"))
			.andExpect(jsonPath("$.accuracy").value(50.0))
			.andExpect(jsonPath("$.closedBy").value("it-asset-manager"))
			.andExpect(jsonPath("$.locations[0].found").value(2));
		mvc.perform(post("/api/v1/opnames/%d/close".formatted(id)).with(user("it-asset-manager")))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_IN_PROGRESS"));
		var pdf = mvc.perform(get("/api/v1/opnames/%d/report".formatted(id)).with(user("it-asset-manager")))
			.andExpect(status().isOk())
			.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().contentType(MediaType.APPLICATION_PDF))
			.andReturn().getResponse().getContentAsByteArray();
		try (var doc = org.apache.pdfbox.Loader.loadPDF(pdf)) {
			var text = new org.apache.pdfbox.text.PDFTextStripper().getText(doc);
			assertThat(text).contains("LAPORAN STOCK OPNAME", "50.00 %", tags.get(2), tags.get(3), "Not scanned", "Missing")
				.doesNotContain(tags.get(0));
		}
		mvc.perform(post("/api/v1/opnames/" + id + "/scans").with(auditor(email)).contentType(MediaType.APPLICATION_JSON)
				.content("{\"scans\":[{\"clientUuid\":\"%s\",\"locationId\":%d,\"tag\":\"%s\",\"result\":\"FOUND\",\"scannedAt\":\"2026-12-10T09:00:00+07:00\"}]}"
					.formatted(UUID.randomUUID(), room, tags.get(3))))
			.andExpect(jsonPath("$.rejected[0].code").value("NOT_IN_PROGRESS"));
		mvc.perform(get("/api/v1/opnames").param("status", "CLOSED").param("q", "Scan").with(user("it-asset-manager")))
			.andExpect(jsonPath("$.items[?(@.id == %d)].accuracy".formatted(id)).value(50.0));
	}

	private ResultActions resolve(long id, long scanId, String body) throws Exception {
		return save(post("/api/v1/opnames/%d/scans/%d/resolve".formatted(id, scanId)), "it-asset-manager", body);
	}

	private String asset(String group, long locationId) throws Exception {
		int n = SEQ.incrementAndGet();
		long category = id(mvc.perform(post("/api/v1/categories").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"group\":\"%s\",\"fields\":{\"code\":\"O%d\",\"name\":\"Opname %d\",\"tagPrefix\":\"O%d\",\"depreciation\":{}}}"
					.formatted(group, n, n, n))).andExpect(status().isCreated()));
		var json = mvc.perform(post("/api/v1/assets").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"categoryId\":%d,\"name\":\"Desk\",\"condition\":\"GOOD\",\"locationId\":%d}".formatted(category, locationId)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(json, "$.tag");
	}

	private long employee() throws Exception {
		return employee("opname-auditor-" + SEQ.incrementAndGet() + "@example.com");
	}

	private long employee(String email) throws Exception {
		return id(mvc.perform(post("/api/v1/employees").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Auditor %d\",\"email\":\"%s\",\"status\":\"ACTIVE\"}".formatted(SEQ.incrementAndGet(), email)))
			.andExpect(status().isCreated()));
	}

	/** A signed-in auditor linked to their employee record by verified email. */
	static RequestPostProcessor auditor(String email) {
		return jwt().jwt(j -> j.subject("sub-" + email).claim("preferred_username", email).claim("email", email)
			.claim("email_verified", true).claim("realm_access", Map.of("roles", List.of("auditor"))));
	}

	/** Starts an IT opname over {@code locations}, each audited by {@code auditor}. */
	private long started(long auditor, long... locations) throws Exception {
		var list = new StringBuilder();
		for (long l : locations) list.append(list.isEmpty() ? "" : ",").append("{\"locationId\":%d,\"auditorIds\":[%d]}".formatted(l, auditor));
		long id = id(save(post("/api/v1/opnames"), "it-asset-manager",
				"{\"name\":\"Scan %d\",\"periodStart\":\"2026-12-01\",\"periodEnd\":\"2026-12-31\",\"group\":\"IT\",\"locations\":[%s]}"
					.formatted(SEQ.incrementAndGet(), list)).andExpect(status().isCreated()));
		mvc.perform(post("/api/v1/opnames/" + id + "/start").with(user("it-asset-manager"))).andExpect(status().isOk());
		return id;
	}

	private long location(Long parentId, String kind) throws Exception {
		var name = "Opname " + kind + " " + SEQ.incrementAndGet();
		var body = parentId == null ? "{\"kind\":\"%s\",\"name\":\"%s\"}".formatted(kind, name)
				: "{\"parentId\":%d,\"kind\":\"%s\",\"name\":\"%s\"}".formatted(parentId, kind, name);
		return id(mvc.perform(post("/api/v1/locations").with(user("admin")).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isCreated()));
	}

	private static long id(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static RequestPostProcessor user(String role) {
		return jwt().jwt(j -> j.claim("preferred_username", role).claim("realm_access", Map.of("roles", List.of(role))));
	}

}
