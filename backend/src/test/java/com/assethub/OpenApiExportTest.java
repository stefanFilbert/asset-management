package com.assethub;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;

import com.assethub.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** Writes target/openapi.json, the input for the frontend client generator (frontend: npm run api:generate). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class OpenApiExportTest {

	@Autowired
	MockMvc mvc;

	@Test
	void exportsOpenApiDocument() throws Exception {
		var json = mvc.perform(get("/api/v1/openapi")).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		Files.writeString(Path.of("target/openapi.json"), json);
	}

}
