package com.assethub.auditlog;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import com.assethub.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class AuditLogTest {

	@Autowired MockMvc mvc;
	@Autowired AuditLog auditLog;
	@Autowired TransactionTemplate tx;
	@Autowired JdbcTemplate jdbc;

	@Test
	void recordsAndSearchesByEntity() throws Exception {
		tx.executeWithoutResult(s -> auditLog.record(AuditAction.UPDATE, "test-entity", "42",
				Map.of("status", "AVAILABLE"), Map.of("status", "IN_USE")));

		mvc.perform(get("/api/v1/audit-log").param("entity", "test-entity").param("entityId", "42").with(admin()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(1))
			.andExpect(jsonPath("$.items[0].action").value("UPDATE"))
			.andExpect(jsonPath("$.items[0].after.status").value("IN_USE"));
	}

	@Test
	void refusesToRecordOutsideATransaction() {
		assertThatThrownBy(() -> auditLog.record(AuditAction.CREATE, "x", "1", null, null))
			.isInstanceOf(IllegalTransactionStateException.class);
	}

	@Test
	void rowsCannotBeChangedOrDeleted() {
		tx.executeWithoutResult(s -> auditLog.record(AuditAction.CREATE, "immutable", "1", null, Map.of("a", 1)));
		assertThatThrownBy(() -> jdbc.update("UPDATE audit_log SET entity = 'x' WHERE entity = 'immutable'"))
			.hasMessageContaining("append-only");
		assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_log WHERE entity = 'immutable'"))
			.hasMessageContaining("append-only");
	}

	@Test
	void onlyRolesWithAuditLogViewMaySearch() throws Exception {
		mvc.perform(get("/api/v1/audit-log").with(jwt().jwt(j -> j.claim("realm_access", Map.of("roles", List.of("employee"))))))
			.andExpect(status().isForbidden());
	}

	@Test
	void rejectsPageSizeOver100() throws Exception {
		mvc.perform(get("/api/v1/audit-log").param("size", "500").with(admin()))
			.andExpect(status().isBadRequest());
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor admin() {
		return jwt().jwt(j -> j.claim("realm_access", Map.of("roles", List.of("admin"))));
	}

}
