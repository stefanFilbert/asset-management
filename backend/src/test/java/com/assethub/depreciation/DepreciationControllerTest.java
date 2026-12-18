package com.assethub.depreciation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import com.assethub.depreciation.internal.DepreciationService;
import com.assethub.shared.time.AppTime;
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

/**
 * Months are global and never change once closed, so one test walks the whole order: first month with catch-up,
 * recalculation, close, the next month from stored rows, the monthly job, and book values on dates.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class DepreciationControllerTest {

	private static final String PURCHASED = "2025-01-15";

	@Autowired MockMvc mvc;

	@Autowired DSLContext dsl;

	@Autowired DepreciationService service;

	@Test
	void monthsAreCalculatedInOrderClosedForGoodAndGiveBookValues() throws Exception {
		var lastEnded = YearMonth.now(AppTime.ZONE).minusMonths(1);
		var first = lastEnded.minusMonths(2);
		var second = first.plusMonths(1);
		var run = "D" + System.nanoTime() % 100_000_000L;
		var straight = asset(run, "IT", "\"purchaseCost\":12000000,\"purchaseDate\":\"%s\",\"depreciationMethod\":\"STRAIGHT_LINE\",\"usefulLifeMonths\":48".formatted(PURCHASED));
		var declining = asset(run, "COMPANY", "\"purchaseCost\":12000000,\"purchaseDate\":\"%s\",\"depreciationMethod\":\"DECLINING_BALANCE\",\"usefulLifeMonths\":48".formatted(PURCHASED));
		var none = asset(run, "IT", "\"purchaseCost\":5000000,\"purchaseDate\":\"%s\",\"depreciationMethod\":\"NONE\"".formatted(PURCHASED));
		var draft = asset(run, "IT", "\"draft\":true,\"purchaseCost\":5000000,\"purchaseDate\":\"%s\",\"depreciationMethod\":\"STRAIGHT_LINE\",\"usefulLifeMonths\":48".formatted(PURCHASED));

		mvc.perform(get("/api/v1/depreciation/periods").with(user("finance")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.periods").isEmpty())
			.andExpect(jsonPath("$.nextPeriod").value(lastEnded.toString()));
		mvc.perform(get("/api/v1/depreciation/periods").with(user("it-asset-manager"))).andExpect(status().isForbidden());
		calculate("it-asset-manager", first).andExpect(status().isForbidden());
		calculate("finance", lastEnded.plusMonths(1)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MONTH_NOT_ENDED"));
		mvc.perform(post("/api/v1/depreciation/periods/2026-13/calculate").with(user("finance")))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_PERIOD"));

		// first month: caught up from the purchase month
		long months = ChronoUnit.MONTHS.between(YearMonth.of(2025, 1), first) + 1;
		calculate("finance", first).andExpect(status().isOk())
			.andExpect(jsonPath("$.period").value(first.toString()))
			.andExpect(jsonPath("$.closedAt").doesNotExist())
			.andExpect(jsonPath("$.assets").value(Matchers.greaterThanOrEqualTo(2)));
		entries(first, straight)
			.andExpect(jsonPath("$.items[0].amount").value(250000.0))
			.andExpect(jsonPath("$.items[0].accumulated").value(250000.0 * months))
			.andExpect(jsonPath("$.items[0].bookValue").value(12000000 - 250000.0 * months));
		entries(first, declining).andExpect(jsonPath("$.total").value(1));
		entries(first, none).andExpect(jsonPath("$.total").value(0));
		entries(first, draft).andExpect(jsonPath("$.total").value(0));

		calculate("finance", second).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PREVIOUS_PERIOD_OPEN"));
		calculate("finance", first).andExpect(status().isOk()); // an open month may be calculated again
		mvc.perform(post("/api/v1/depreciation/periods/%s/close".formatted(first)).with(user("finance")))
			.andExpect(status().isOk()).andExpect(jsonPath("$.closedBy").value("finance"));
		mvc.perform(post("/api/v1/depreciation/periods/%s/close".formatted(first)).with(user("finance")))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PERIOD_CLOSED"));
		calculate("finance", first).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PERIOD_CLOSED"));
		// calculating and closing are in the audit log with who, when and before/after (SRS §10 criterion 6)
		assertThat(dsl.fetchValue("""
				SELECT string_agg(action || ' ' || coalesce(before::text, '-') || ' ' || (jsonb_exists(after, 'assets') OR jsonb_exists(after, 'closed'))::text, ', ' ORDER BY id)
				FROM audit_log WHERE entity = 'depreciation_period' AND entity_id = ? AND actor_name = 'finance' AND at > now() - interval '10 minutes'""",
				first.toString()))
			.asString().contains("CREATE - true").contains("UPDATE - true").contains("STATUS_CHANGE {\"closed\": false} true");
		calculate("finance", lastEnded).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PERIOD_OUT_OF_ORDER"));
		assertThatThrownBy(() -> dsl.execute("UPDATE depreciation_entry SET amount = 0 WHERE period = ?", first.atDay(1)))
			.hasMessageContaining("closed");
		assertThatThrownBy(() -> dsl.execute("UPDATE depreciation_period SET closed_at = NULL WHERE period = ?", first.atDay(1)))
			.hasMessageContaining("closed");

		// the next month continues from the stored one
		calculate("finance", second).andExpect(status().isOk());
		entries(second, straight).andExpect(jsonPath("$.items[0].accumulated").value(250000.0 * (months + 1)));

		// the monthly job waits while a month is open, then calculates the month that just ended
		assertThat(service.calculateIfDue(lastEnded)).isFalse();
		mvc.perform(post("/api/v1/depreciation/periods/%s/close".formatted(second)).with(user("finance"))).andExpect(status().isOk());
		assertThat(service.calculateIfDue(lastEnded)).isTrue();
		mvc.perform(get("/api/v1/depreciation/periods").with(user("finance")))
			.andExpect(jsonPath("$.periods.length()").value(3))
			.andExpect(jsonPath("$.periods[0].period").value(lastEnded.toString()))
			.andExpect(jsonPath("$.periods[0].calculatedBy").doesNotExist())
			.andExpect(jsonPath("$.periods[0].totals[0].currency").value("IDR"))
			.andExpect(jsonPath("$.nextPeriod").doesNotExist());

		// book value on a date (FR-DPR-03)
		bookValue("finance", straight, second.atEndOfMonth().toString()).andExpect(status().isOk())
			.andExpect(jsonPath("$.bookValue").value(12000000 - 250000.0 * (months + 1)))
			.andExpect(jsonPath("$.entries.length()").value(3))
			.andExpect(jsonPath("$.entries[1].closed").value(true));
		bookValue("finance", straight, second.atDay(15).toString())
			.andExpect(jsonPath("$.bookValue").value(12000000 - 250000.0 * months));
		bookValue("finance", straight, first.minusMonths(1).toString()).andExpect(jsonPath("$.bookValue").doesNotExist());
		bookValue("finance", none, "2026-01-01").andExpect(jsonPath("$.bookValue").value(5000000.0));
		bookValue("finance", none, "2024-12-31").andExpect(jsonPath("$.bookValue").doesNotExist());
		bookValue("it-asset-manager", straight, "2026-01-01").andExpect(status().isOk());
		bookValue("it-asset-manager", declining, "2026-01-01").andExpect(status().isNotFound());
		bookValue("employee", straight, "2026-01-01").andExpect(status().isForbidden());
	}

	private ResultActions calculate(String role, YearMonth month) throws Exception {
		return mvc.perform(post("/api/v1/depreciation/periods/%s/calculate".formatted(month)).with(user(role)));
	}

	private ResultActions entries(YearMonth month, String tag) throws Exception {
		return mvc.perform(get("/api/v1/depreciation/periods/%s/entries".formatted(month)).param("q", tag).with(user("finance")))
			.andExpect(status().isOk());
	}

	private ResultActions bookValue(String role, String tag, String at) throws Exception {
		return mvc.perform(get("/api/v1/depreciation/assets/" + tag).param("at", at).with(user(role)));
	}

	private String asset(String run, String group, String fields) throws Exception {
		var prefix = run + group.charAt(0) + System.nanoTime() % 1000;
		var category = JsonPath.read(mvc.perform(post("/api/v1/categories").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"group\":\"%s\",\"fields\":{\"code\":\"%s\",\"name\":\"%s\",\"tagPrefix\":\"%s\",\"depreciation\":{}}}"
					.formatted(group, prefix, prefix, prefix)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
		var json = mvc.perform(post("/api/v1/assets").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"categoryId\":%s,\"name\":\"Depreciating\",\"condition\":\"GOOD\",%s}".formatted(category, fields)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(json, "$.tag");
	}

	private static RequestPostProcessor user(String role) {
		return jwt().jwt(j -> j.claim("preferred_username", role).claim("realm_access", Map.of("roles", List.of(role))));
	}

}
