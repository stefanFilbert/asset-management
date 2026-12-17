package com.assethub.asset;

import static com.assethub.shared.jooq.Tables.ASSET;
import static com.assethub.shared.jooq.Tables.AUDIT_LOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.assethub.shared.crypto.Encryptor;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AssetControllerTest {

	private static final AtomicInteger SEQ = new AtomicInteger();

	@Autowired MockMvc mvc;

	@Autowired DSLContext dsl;

	@Autowired Encryptor encryptor;

	@Test
	void tagsComeFromTheCategoryAndDepreciationDefaultsApply() throws Exception {
		var c = category("IT", "{\"method\":\"STRAIGHT_LINE\",\"taxGroup\":1}");
		create("it-asset-manager", asset(c.id, "\"purchaseCost\":15000000.50"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.tag").value(c.prefix + "-00001"))
			.andExpect(jsonPath("$.status").value("AVAILABLE"))
			.andExpect(jsonPath("$.purchaseCost").value(15000000.50))
			.andExpect(jsonPath("$.purchaseCurrency").value("IDR"))
			.andExpect(jsonPath("$.depreciationMethod").value("STRAIGHT_LINE"))
			.andExpect(jsonPath("$.usefulLifeMonths").value(48))
			.andExpect(jsonPath("$.bookValue").value(Matchers.nullValue())); // no month calculated yet
		create("it-asset-manager", asset(c.id, "")).andExpect(jsonPath("$.tag").value(c.prefix + "-00002"));
	}

	@Test
	void managersStayInTheirGroupAndFinanceCannotEdit() throws Exception {
		var company = category("COMPANY", "{}");
		create("it-asset-manager", asset(company.id, "")).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("OUT_OF_SCOPE"));
		create("finance", asset(company.id, "")).andExpect(status().isForbidden());
		var tag = tag(create("ga-asset-manager", asset(company.id, "")));
		mvc.perform(get("/api/v1/assets/" + tag).with(user("it-asset-manager"))).andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/assets/" + tag).with(user("finance"))).andExpect(status().isOk());
	}

	@Test
	void requiredCustomFieldsMayWaitOnlyInDrafts() throws Exception {
		var c = category("IT", "{}");
		fields(c.id, "[{\"key\":\"ram_gb\",\"label\":\"RAM\",\"type\":\"NUMBER\",\"required\":true}]");
		create("admin", asset(c.id, "")).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_CUSTOM_FIELDS"))
			.andExpect(jsonPath("$.errors.ram_gb").value("REQUIRED"));
		create("admin", asset(c.id, "\"draft\":true")).andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("DRAFT"));
		create("admin", asset(c.id, "\"customFields\":{\"ram_gb\":\"16\"}")).andExpect(jsonPath("$.customFields.ram_gb").value(16));
	}

	@Test
	void serialIsUniquePerCategory() throws Exception {
		var a = category("IT", "{}");
		var b = category("IT", "{}");
		create("admin", asset(a.id, "\"serial\":\"SN-1\"")).andExpect(status().isCreated());
		create("admin", asset(a.id, "\"serial\":\"sn-1\"")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.constraint").value("asset_serial_unique"));
		create("admin", asset(b.id, "\"serial\":\"SN-1\"")).andExpect(status().isCreated());
	}

	@Test
	void encryptedFieldsAreNeverReturnedAndSurviveUpdates() throws Exception {
		var c = category("IT", "{}");
		fields(c.id, "[{\"key\":\"bios_password\",\"label\":\"BIOS\",\"type\":\"ENCRYPTED_TEXT\",\"required\":true}]");
		var created = create("admin", asset(c.id, "\"customFields\":{\"bios_password\":\"hunter2\"}"))
			.andExpect(jsonPath("$.customFields.bios_password").doesNotExist())
			.andExpect(jsonPath("$.secretFields[0]").value("bios_password"));
		var tag = tag(created);
		assertThat(storedSecret(tag)).isEqualTo("hunter2");
		assertThat(dsl.resultQuery("SELECT string_agg(after::text, '') FROM audit_log WHERE entity = 'asset'").fetchOne(0, String.class))
			.doesNotContain("hunter2");

		// The client does not send the secret back: it stays (and the required check still passes)
		update("admin", tag, 0, asset(c.id, "\"name\":\"Renamed\"")).andExpect(status().isOk());
		assertThat(storedSecret(tag)).isEqualTo("hunter2");
		update("admin", tag, 1, asset(c.id, "\"customFields\":{\"bios_password\":\"new-one\"}")).andExpect(status().isOk());
		assertThat(storedSecret(tag)).isEqualTo("new-one");
	}

	@Test
	void staleVersionIsRejected() throws Exception {
		var c = category("IT", "{}");
		var tag = tag(create("admin", asset(c.id, "")));
		mvc.perform(get("/api/v1/assets/" + tag).with(user("admin"))).andExpect(header().string("ETag", "\"0\""));
		update("admin", tag, 0, asset(c.id, "\"name\":\"First\"")).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
		update("admin", tag, 0, asset(c.id, "\"name\":\"Second\"")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
	}

	@Test
	void costIsHiddenAndKeptWithoutCostPermission() throws Exception {
		storeKeeper();
		var c = category("IT", "{}");
		var tag = tag(create("admin", asset(c.id, "\"purchaseCost\":1000,\"purchaseCurrency\":\"USD\"")));
		mvc.perform(get("/api/v1/assets/" + tag).with(user("admin")))
			.andExpect(jsonPath("$.bookValue").value(1000)); // not depreciating: the cost
		mvc.perform(get("/api/v1/assets/" + tag).with(user("store-keeper")))
			.andExpect(jsonPath("$.purchaseCost").value(Matchers.nullValue()))
			.andExpect(jsonPath("$.bookValue").value(Matchers.nullValue()));
		update("store-keeper", tag, 0, asset(c.id, "\"purchaseCost\":1,\"purchaseCurrency\":\"IDR\"")).andExpect(status().isOk());
		assertThat(dsl.fetchValue(ASSET.PURCHASE_COST, ASSET.TAG.eq(tag))).isEqualByComparingTo("1000");
		assertThat(dsl.fetchValue(ASSET.PURCHASE_CURRENCY, ASSET.TAG.eq(tag))).isEqualTo("USD");
	}

	@Test
	void departmentHeadSeesOwnDepartmentOnlyWithVerifiedEmail() throws Exception {
		long dept = id(mvc.perform(post("/api/v1/departments").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"D%1$d\",\"name\":\"Dept %1$d\",\"siteIds\":[]}".formatted(SEQ.incrementAndGet()))));
		var email = "head" + SEQ.incrementAndGet() + "@example.com";
		mvc.perform(post("/api/v1/employees").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"Head\",\"email\":\"%s\",\"departmentId\":%d,\"status\":\"ACTIVE\"}".formatted(email, dept)))
			.andExpect(status().isCreated());
		var c = category("COMPANY", "{}");
		var mine = tag(create("admin", asset(c.id, "\"departmentId\":%d,\"purchaseCost\":5".formatted(dept))));
		var other = tag(create("admin", asset(c.id, "")));

		var spoofed = jwt().jwt(j -> j.subject("spoof-" + email).claim("email", email).claim("email_verified", false)
			.claim("realm_access", Map.of("roles", List.of("department-head"))));
		mvc.perform(get("/api/v1/assets/" + mine).with(spoofed)).andExpect(status().isNotFound());

		var head = jwt().jwt(j -> j.subject("head-" + email).claim("email", email).claim("email_verified", true)
			.claim("realm_access", Map.of("roles", List.of("department-head"))));
		mvc.perform(get("/api/v1/assets/" + mine).with(head)).andExpect(status().isOk())
			.andExpect(jsonPath("$.purchaseCost").value(Matchers.nullValue()));
		mvc.perform(get("/api/v1/assets/" + other).with(head)).andExpect(status().isNotFound());
		assertThat(dsl.fetchCount(AUDIT_LOG, AUDIT_LOG.ENTITY.eq("employee").and(AUDIT_LOG.ACTION.eq("UPDATE")))).isPositive();
	}

	@Test
	void statusFollowsTheLifeCycle() throws Exception {
		var c = category("IT", "{}");
		fields(c.id, "[{\"key\":\"ram_gb\",\"label\":\"RAM\",\"type\":\"NUMBER\",\"required\":true}]");
		var tag = tag(create("admin", asset(c.id, "\"draft\":true")));
		moveTo(tag, "AVAILABLE").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.ram_gb").value("REQUIRED"));
		update("admin", tag, 0, asset(c.id, "\"customFields\":{\"ram_gb\":8}")).andExpect(status().isOk());
		moveTo(tag, "AVAILABLE").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("AVAILABLE"));
		moveTo(tag, "IN_USE").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
		moveTo(tag, "DISPOSED").andExpect(status().isConflict());
		moveTo(tag, "RETIRED").andExpect(status().isOk());
		moveTo(tag, "DISPOSED").andExpect(status().isOk());
		moveTo(tag, "AVAILABLE").andExpect(status().isConflict());
		update("admin", tag, 4, asset(c.id, "\"customFields\":{\"ram_gb\":8}")).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ASSET_DISPOSED"));
		assertThat(dsl.fetchCount(AUDIT_LOG, AUDIT_LOG.ACTION.eq("STATUS_CHANGE").and(AUDIT_LOG.AFTER.cast(String.class).contains("old")))).isEqualTo(3);
	}

	@Test
	void everyStatusChangeIsAllowedOnlyAlongTheMachine() {
		assertThat(AssetStatus.DRAFT.next()).containsExactly(AssetStatus.AVAILABLE);
		assertThat(AssetStatus.DISPOSED.next()).isEmpty();
		for (var s : AssetStatus.values()) {
			assertThat(s.canMoveTo(s)).as(s + " to itself").isFalse();
			assertThat(s.canMoveTo(AssetStatus.DRAFT)).as("back to draft from " + s).isFalse();
		}
	}

	private ResultActions moveTo(String tag, String status) throws Exception {
		return mvc.perform(post("/api/v1/assets/" + tag + "/status").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"status\":\"%s\",\"reason\":\"old\"}".formatted(status)));
	}

	@Test
	void historyShowsChangesWithoutCostOrIpForOthers() throws Exception {
		storeKeeper();
		var c = category("IT", "{}");
		var tag = tag(create("admin", asset(c.id, "\"purchaseCost\":777")));
		update("admin", tag, 0, asset(c.id, "\"name\":\"Renamed\",\"purchaseCost\":888")).andExpect(status().isOk());
		mvc.perform(get("/api/v1/assets/" + tag + "/history").with(user("admin")))
			.andExpect(jsonPath("$.total").value(2))
			.andExpect(jsonPath("$.items[0].action").value("UPDATE"))
			.andExpect(jsonPath("$.items[0].after.name").value("Renamed"))
			.andExpect(jsonPath("$.items[0].after.purchaseCost").value(888))
			.andExpect(jsonPath("$.items[0].ip").doesNotExist());
		mvc.perform(get("/api/v1/assets/" + tag + "/history").with(user("store-keeper")))
			.andExpect(jsonPath("$.items[0].after.name").value("Renamed"))
			.andExpect(jsonPath("$.items[0].after.purchaseCost").doesNotExist())
			.andExpect(jsonPath("$.items[0].before.purchaseCost").doesNotExist());
		mvc.perform(get("/api/v1/assets/" + tag + "/history").with(user("ga-asset-manager"))).andExpect(status().isNotFound());
	}

	// --- helpers

	/** A role that may edit IT assets but not see their cost. */
	private void storeKeeper() {
		dsl.execute("INSERT INTO role_permission (role, permission, scope) VALUES ('store-keeper', 'ASSET_VIEW', 'IT'), ('store-keeper', 'ASSET_EDIT', 'IT') ON CONFLICT DO NOTHING");
	}

	record Category(long id, String prefix) {
	}

	private Category category(String group, String depreciation) throws Exception {
		int n = SEQ.incrementAndGet();
		var prefix = "T" + n;
		var body = "{\"group\":\"%s\",\"fields\":{\"code\":\"C%d\",\"name\":\"Cat %d\",\"tagPrefix\":\"%s\",\"depreciation\":%s}}"
			.formatted(group, n, n, prefix, depreciation);
		return new Category(id(mvc.perform(post("/api/v1/categories").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
			.content(body)).andExpect(status().isCreated())), prefix);
	}

	private void fields(long categoryId, String json) throws Exception {
		mvc.perform(put("/api/v1/categories/" + categoryId + "/fields").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
			.content(json)).andExpect(status().isOk());
	}

	/** A valid request body; {@code extra} adds or overrides fields (later keys win in Jackson). */
	private static String asset(long categoryId, String extra) {
		return "{\"categoryId\":%d,\"name\":\"Laptop\",\"condition\":\"GOOD\"%s}".formatted(categoryId, extra.isEmpty() ? "" : "," + extra);
	}

	private ResultActions create(String role, String body) throws Exception {
		return mvc.perform(post("/api/v1/assets").with(user(role)).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions update(String role, String tag, long version, String body) throws Exception {
		return mvc.perform(put("/api/v1/assets/" + tag).with(user(role)).header("If-Match", "\"" + version + "\"")
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private String storedSecret(String tag) {
		var raw = dsl.resultQuery("SELECT custom_fields->'bios_password'->>'enc' FROM asset WHERE tag = ?", tag).fetchOne(0, String.class);
		return encryptor.decrypt(raw);
	}

	private static String tag(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.tag");
	}

	private static long id(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static RequestPostProcessor user(String role) {
		return jwt().jwt(j -> j.claim("preferred_username", role).claim("realm_access", Map.of("roles", List.of(role))));
	}

}
