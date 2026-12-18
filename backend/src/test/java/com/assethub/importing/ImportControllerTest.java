package com.assethub.importing;

import static com.assethub.shared.jooq.Tables.ASSET;
import static com.assethub.shared.jooq.Tables.AUDIT_LOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import com.assethub.support.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.hamcrest.Matchers;
import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class ImportControllerTest {

	private static final AtomicInteger SEQ = new AtomicInteger();

	@Autowired MockMvc mvc;

	@Autowired DSLContext dsl;

	@Test
	void templateListsColumnsFieldsAndCodes() throws Exception {
		var c = category("IT", null);
		var sub = category("IT", c.id);
		fields(c.id, "[{\"key\":\"ram_gb\",\"label\":\"RAM\",\"type\":\"NUMBER\",\"required\":true}]");
		fields(sub.id, "[{\"key\":\"os\",\"label\":\"OS\",\"type\":\"DROPDOWN\",\"required\":false,\"options\":[\"Windows\",\"macOS\"]}]");
		var room = room();
		var bytes = mvc.perform(get("/api/v1/imports/template").param("categoryId", String.valueOf(c.id)).with(user("it-asset-manager")))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Disposition", Matchers.containsString("import-" + c.code + ".xlsx")))
			.andReturn().getResponse().getContentAsByteArray();
		try (var book = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
			var header = book.getSheet("Assets").getRow(0);
			assertThat(header.getCell(0).getStringCellValue()).isEqualTo("category");
			assertThat(header.getCell(header.getLastCellNum() - 2).getStringCellValue()).isEqualTo("custom.ram_gb");
			assertThat(header.getCell(header.getLastCellNum() - 1).getStringCellValue()).isEqualTo("custom.os");
			var help = book.getSheet("Help");
			var os = help.getRow(help.getLastRowNum());
			assertThat(os.getCell(2).getStringCellValue()).contains("Only for: " + sub.code);
			assertThat(os.getCell(4).getStringCellValue()).isEqualTo("Windows, macOS");
			var lists = book.getSheet("Lists");
			var paths = new StringBuilder();
			lists.forEach(r -> paths.append(r.getCell(3).getStringCellValue()).append('\n'));
			assertThat(paths).contains(room.path);
		}
		mvc.perform(get("/api/v1/imports/template").param("categoryId", String.valueOf(c.id)).with(user("ga-asset-manager")))
			.andExpect(status().isForbidden());
		mvc.perform(get("/api/v1/imports/template").param("categoryId", String.valueOf(c.id)).with(user("finance")))
			.andExpect(status().isForbidden());
	}

	@Test
	void dryRunReportsEveryErrorAndChangesNothing() throws Exception {
		var c = category("IT", null);
		fields(c.id, "[{\"key\":\"ram_gb\",\"label\":\"RAM\",\"type\":\"NUMBER\",\"required\":true}]");
		var csv = """
				name,serial,condition,location,purchase_cost,purchase_date,custom.ram_gb
				Laptop A,SN-1,good,,15.000.000,31/12/2025,16
				,SN-2,SHINY,Nowhere,abc,2025-13-01,
				Laptop C,SN-3,,,,,
				Laptop D,sn-1,,,,,8
				""";
		run(c.id, "ALL_OR_NOTHING", true, "assets.csv", csv.getBytes(StandardCharsets.UTF_8))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.batch.status").value("CHECKED"))
			.andExpect(jsonPath("$.batch.totalRows").value(4))
			.andExpect(jsonPath("$.batch.validRows").value(1))
			.andExpect(jsonPath("$.tags").isEmpty())
			.andExpect(jsonPath("$.errors[?(@.row == 3)].column", Matchers.containsInAnyOrder("name", "condition", "location",
					"purchase_cost", "purchase_date", "custom.ram_gb")))
			.andExpect(jsonPath("$.errors[?(@.row == 4)].column").value("custom.ram_gb"))
			.andExpect(jsonPath("$.errors[?(@.row == 4)].code").value("REQUIRED"))
			.andExpect(jsonPath("$.errors[?(@.row == 5)].code").value("DUPLICATE_SERIAL"));
		assertThat(dsl.fetchCount(ASSET, ASSET.CATEGORY_ID.eq(c.id))).isZero();

		// Nothing was kept, not even the tag numbers the dry run used
		var csvOk = "name,serial,custom.ram_gb\nLaptop,SN-9,16\n";
		run(c.id, "ALL_OR_NOTHING", false, "ok.csv", csvOk.getBytes(StandardCharsets.UTF_8))
			.andExpect(jsonPath("$.batch.status").value("IMPORTED"))
			.andExpect(jsonPath("$.tags[0]").value(c.prefix + "-00001"));
	}

	@Test
	void allOrNothingRejectsAndValidRowsImportsTheRest() throws Exception {
		var c = category("COMPANY", null);
		var csv = "name;serial\nDesk 1;S1\nDesk 2;S1\nDesk 3;S3\n".getBytes(StandardCharsets.UTF_8);
		run(c.id, "ALL_OR_NOTHING", false, "desks.csv", csv, "ga-asset-manager")
			.andExpect(jsonPath("$.batch.status").value("REJECTED"))
			.andExpect(jsonPath("$.tags").isEmpty());
		assertThat(dsl.fetchCount(ASSET, ASSET.CATEGORY_ID.eq(c.id))).isZero();

		var id = id(run(c.id, "VALID_ROWS", false, "desks.csv", csv, "ga-asset-manager")
			.andExpect(jsonPath("$.batch.status").value("PARTIAL"))
			.andExpect(jsonPath("$.batch.validRows").value(2))
			.andExpect(jsonPath("$.errors[0].row").value(3))
			.andExpect(jsonPath("$.tags", Matchers.contains(c.prefix + "-00001", c.prefix + "-00002"))));
		assertThat(dsl.fetch("SELECT name FROM asset WHERE category_id = ? ORDER BY tag", c.id).getValues(0, String.class))
			.containsExactly("Desk 1", "Desk 3");
		assertThat(dsl.fetchCount(AUDIT_LOG, AUDIT_LOG.ENTITY.eq("asset").and(AUDIT_LOG.ACTION.eq("CREATE"))
			.and(AUDIT_LOG.AFTER.cast(String.class).contains(c.prefix + "-0000")))).isEqualTo(2);
		assertThat(dsl.fetchCount(AUDIT_LOG, AUDIT_LOG.ENTITY.eq("import_batch").and(AUDIT_LOG.ENTITY_ID.eq(String.valueOf(id))))).isOne();

		// Batches are seen only within the importer's asset groups
		mvc.perform(get("/api/v1/imports/" + id).with(user("ga-asset-manager"))).andExpect(status().isOk())
			.andExpect(jsonPath("$.batch.fileName").value("desks.csv"));
		mvc.perform(get("/api/v1/imports/" + id).with(user("it-asset-manager"))).andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/imports").with(user("it-asset-manager")))
			.andExpect(jsonPath("$.items[?(@.id == %d)]".formatted(id)).isEmpty());
		mvc.perform(get("/api/v1/imports").with(user("admin")))
			.andExpect(jsonPath("$.items[?(@.id == %d)].categoryName".formatted(id)).value("Cat " + c.code.substring(1)));
	}

	@Test
	void importsMoreRowsThanOneInsertHoldsAndRejectsSerialsAlreadyStored() throws Exception {
		var c = category("COMPANY", null);
		run(c.id, "ALL_OR_NOTHING", false, "first.csv", "name,serial\nChair,TAKEN-1\n".getBytes(StandardCharsets.UTF_8), "ga-asset-manager")
			.andExpect(jsonPath("$.batch.status").value("IMPORTED"));

		var csv = new StringBuilder("name,serial\n");
		for (int i = 1; i <= 1100; i++) csv.append("Chair ").append(i).append(",S-").append(i).append('\n');
		csv.append("Chair again,taken-1\n");
		run(c.id, "VALID_ROWS", false, "chairs.csv", csv.toString().getBytes(StandardCharsets.UTF_8), "ga-asset-manager")
			.andExpect(jsonPath("$.batch.status").value("PARTIAL"))
			.andExpect(jsonPath("$.batch.validRows").value(1100))
			.andExpect(jsonPath("$.errors[0].row").value(1102))
			.andExpect(jsonPath("$.errors[0].code").value("DUPLICATE_SERIAL"))
			.andExpect(jsonPath("$.tags[0]").value(c.prefix + "-00002"))
			.andExpect(jsonPath("$.tags[1099]").value(c.prefix + "-01101"));

		assertThat(dsl.fetchValue("SELECT name FROM asset WHERE tag = ?", c.prefix + "-01101")).isEqualTo("Chair 1100");
		assertThat(dsl.fetchCount(ASSET, ASSET.CATEGORY_ID.eq(c.id))).isEqualTo(1101);
		assertThat(dsl.fetchCount(AUDIT_LOG, AUDIT_LOG.ENTITY.eq("asset").and(AUDIT_LOG.ACTION.eq("CREATE"))
			.and(AUDIT_LOG.AFTER.cast(String.class).contains("\"" + c.prefix + "-")))).isEqualTo(1101);
	}

	@Test
	void readsTypedExcelCellsSubCategoriesAndLookups() throws Exception {
		var c = category("IT", null);
		var sub = category("IT", c.id);
		fields(sub.id, "[{\"key\":\"bought_used\",\"label\":\"Used\",\"type\":\"BOOLEAN\",\"required\":false}]");
		var room = room();
		var dept = department();
		var book = new XSSFWorkbook();
		var sheet = book.createSheet("Assets");
		var header = List.of("category", "name", "serial", "location", "department", "purchase_cost", "purchase_currency", "purchase_date",
				"depreciation_method", "useful_life_months", "custom.bought_used");
		var row = sheet.createRow(0);
		for (int i = 0; i < header.size(); i++) row.createCell(i).setCellValue(header.get(i));
		row = sheet.createRow(1);
		row.createCell(0).setCellValue(sub.code.toLowerCase());
		row.createCell(1).setCellValue("Server");
		row.createCell(2).setCellValue(123456789012d); // a serial typed as a number
		row.createCell(3).setCellValue(room.path.replace(" / ", " > ").toUpperCase());
		row.createCell(4).setCellValue(dept);
		row.createCell(5).setCellValue(25_000_000.5);
		row.createCell(6).setCellValue("usd");
		var date = row.createCell(7);
		date.setCellValue(LocalDate.of(2024, 3, 15));
		var style = book.createCellStyle();
		style.setDataFormat(book.createDataFormat().getFormat("dd/mm/yyyy"));
		date.setCellStyle(style);
		row.createCell(8).setCellValue("straight line");
		row.createCell(9).setCellValue(48.0);
		row.createCell(10).setCellValue("ya");
		var out = new ByteArrayOutputStream();
		book.write(out);

		var tag = (String) JsonPath.read(run(c.id, "ALL_OR_NOTHING", false, "assets.xlsx", out.toByteArray())
			.andExpect(jsonPath("$.batch.status").value("IMPORTED"))
			.andReturn().getResponse().getContentAsString(), "$.tags[0]");
		assertThat(tag).startsWith(sub.prefix + "-");
		var a = dsl.fetchSingle(ASSET, ASSET.TAG.eq(tag));
		assertThat(a.getSerial()).isEqualTo("123456789012");
		assertThat(a.getLocationId()).isEqualTo(room.id);
		assertThat(a.getPurchaseCost()).isEqualByComparingTo(new BigDecimal("25000000.50"));
		assertThat(a.getPurchaseCurrency()).isEqualTo("USD");
		assertThat(a.getPurchaseDate()).isEqualTo(LocalDate.of(2024, 3, 15));
		assertThat(a.getUsefulLifeMonths()).isEqualTo(48);
		assertThat(a.getCustomFields().data()).contains("\"bought_used\": true");
	}

	@Test
	void badFilesAndHeadersAreRejectedUpFront() throws Exception {
		var c = category("IT", null);
		run(c.id, "ALL_OR_NOTHING", false, "assets.xlsx", "not a workbook".getBytes()).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("UNREADABLE_FILE"));
		run(c.id, "ALL_OR_NOTHING", false, "assets.csv", "name\n".getBytes()).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("EMPTY_FILE"));
		run(c.id, "ALL_OR_NOTHING", false, "assets.csv", "nama,serial\nLaptop,1\n".getBytes())
			.andExpect(jsonPath("$.batch.status").value("REJECTED"))
			.andExpect(jsonPath("$.errors[*].code", Matchers.contains("UNKNOWN_COLUMN", "MISSING_COLUMN")));
		run(c.id, "ALL_OR_NOTHING", false, "assets.csv", "name\n".concat("x\n".repeat(5_001)).getBytes())
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TOO_MANY_ROWS"));
		run(c.id, "ALL_OR_NOTHING", false, "assets.csv", "name\nx\n".getBytes(), "ga-asset-manager")
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("OUT_OF_SCOPE"));
	}

	// --- helpers

	record Category(long id, String code, String prefix) {
	}

	record Room(long id, String path) {
	}

	private Category category(String group, Long parentId) throws Exception {
		int n = SEQ.incrementAndGet();
		var prefix = "I" + n + "X" + (System.nanoTime() % 1000);
		var code = "C" + n + "I" + (System.nanoTime() % 1000);
		var body = "{\"group\":\"%s\",\"fields\":{\"code\":\"%s\",\"name\":\"Cat %s\",\"parentId\":%s,\"tagPrefix\":\"%s\",\"depreciation\":{}}}"
			.formatted(group, code, code.substring(1), parentId, prefix);
		return new Category(id(mvc.perform(post("/api/v1/categories").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
			.content(body)).andExpect(status().isCreated())), code, prefix);
	}

	private void fields(long categoryId, String json) throws Exception {
		mvc.perform(put("/api/v1/categories/" + categoryId + "/fields").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
			.content(json)).andExpect(status().isOk());
	}

	private Room room() throws Exception {
		int n = SEQ.incrementAndGet();
		long site = location(null, "SITE", "Import Site " + n);
		long floor = location(site, "FLOOR", "Floor " + n);
		long room = location(floor, "ROOM", "Room " + n);
		return new Room(room, "Import Site %1$d / Floor %1$d / Room %1$d".formatted(n));
	}

	private long location(Long parentId, String kind, String name) throws Exception {
		return id(mvc.perform(post("/api/v1/locations").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"parentId\":%s,\"kind\":\"%s\",\"name\":\"%s\"}".formatted(parentId, kind, name))).andExpect(status().isCreated()));
	}

	private String department() throws Exception {
		var code = "ID" + SEQ.incrementAndGet();
		mvc.perform(post("/api/v1/departments").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
			.content("{\"code\":\"%s\",\"name\":\"Dept %s\",\"siteIds\":[]}".formatted(code, code))).andExpect(status().isCreated());
		return code;
	}

	private ResultActions run(long categoryId, String mode, boolean dryRun, String fileName, byte[] content) throws Exception {
		return run(categoryId, mode, dryRun, fileName, content, "it-asset-manager");
	}

	private ResultActions run(long categoryId, String mode, boolean dryRun, String fileName, byte[] content, String role)
			throws Exception {
		return mvc.perform(multipart("/api/v1/imports").file(new MockMultipartFile("file", fileName, null, content))
			.param("categoryId", String.valueOf(categoryId)).param("mode", mode).param("dryRun", String.valueOf(dryRun))
			.with(user(role)));
	}

	private static long id(ResultActions result) throws Exception {
		var body = result.andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, body.contains("\"batch\"") ? "$.batch.id" : "$.id")).longValue();
	}

	private static RequestPostProcessor user(String role) {
		return jwt().jwt(j -> j.claim("preferred_username", role).claim("realm_access", Map.of("roles", List.of(role))));
	}

}
