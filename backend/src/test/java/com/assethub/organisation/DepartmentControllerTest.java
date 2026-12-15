package com.assethub.organisation;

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
class DepartmentControllerTest {

	@Autowired MockMvc mvc;

	@Test
	void createsWithHeadBackupAndSites() throws Exception {
		long head = employee("Rina Head", "rina.head@example.com");
		long backup = employee("Budi Backup", "budi.backup@example.com");
		long site = id(mvc.perform(post("/api/v1/locations").with(as("admin")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"kind\":\"SITE\",\"name\":\"Dept test site\"}")));

		department("""
				{"code":"FIN","name":"Finance","headEmployeeId":%d,"backupApproverId":%d,"costCentre":"CC-100",
				 "siteIds":[%d,%d],"active":true}""".formatted(head, backup, site, site))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.headName").value("Rina Head"))
			.andExpect(jsonPath("$.backupApproverName").value("Budi Backup"))
			.andExpect(jsonPath("$.siteIds.length()").value(1));

		mvc.perform(get("/api/v1/departments").with(as("employee")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[?(@.code == 'FIN')].costCentre").value("CC-100"));
	}

	@Test
	void rejectsParentCycleAndSameHeadAndBackup() throws Exception {
		long parent = id(department("{\"code\":\"OPS\",\"name\":\"Operations\",\"siteIds\":[],\"active\":true}"));
		long child = id(department("{\"code\":\"OPS-W\",\"name\":\"Warehouse\",\"parentId\":%d,\"siteIds\":[],\"active\":true}".formatted(parent)));

		mvc.perform(put("/api/v1/departments/" + parent).with(as("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"code\":\"OPS\",\"name\":\"Operations\",\"parentId\":%d,\"siteIds\":[],\"active\":true}".formatted(child)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_PARENT"));

		long e = employee("Same Person", "same.person@example.com");
		department("{\"code\":\"X1\",\"name\":\"X\",\"headEmployeeId\":%d,\"backupApproverId\":%d,\"siteIds\":[],\"active\":true}".formatted(e, e))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("INVALID_EMPLOYEE"));
	}

	@Test
	void financeEditsOnlyTheCostCentre() throws Exception {
		long id = id(department("{\"code\":\"HR\",\"name\":\"Human Resources\",\"siteIds\":[],\"active\":true}"));

		mvc.perform(put("/api/v1/departments/" + id + "/cost-centre").with(as("finance")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"costCentre\":\"CC-200\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.costCentre").value("CC-200"));
		mvc.perform(put("/api/v1/departments/" + id).with(as("finance")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"code\":\"HR\",\"name\":\"Renamed\",\"siteIds\":[],\"active\":true}"))
			.andExpect(status().isForbidden());
	}

	@Test
	void employeesCanBelongToADepartment() throws Exception {
		long dept = id(department("{\"code\":\"IT\",\"name\":\"IT\",\"siteIds\":[],\"active\":true}"));
		mvc.perform(post("/api/v1/employees").with(as("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Dewi\",\"email\":\"dewi.it@example.com\",\"departmentId\":%d,\"status\":\"ACTIVE\"}".formatted(dept)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.departmentId").value(dept));
		mvc.perform(post("/api/v1/employees").with(as("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Nobody\",\"email\":\"nobody.dept@example.com\",\"departmentId\":999999,\"status\":\"ACTIVE\"}"))
			.andExpect(status().isBadRequest());
	}

	private ResultActions department(String json) throws Exception {
		return mvc.perform(post("/api/v1/departments").with(as("admin")).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private long employee(String name, String email) throws Exception {
		return id(mvc.perform(post("/api/v1/employees").with(as("admin")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"%s\",\"email\":\"%s\",\"status\":\"ACTIVE\"}".formatted(name, email))));
	}

	private static long id(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static RequestPostProcessor as(String role) {
		return jwt().jwt(j -> j.claim("realm_access", Map.of("roles", List.of(role))));
	}

}
