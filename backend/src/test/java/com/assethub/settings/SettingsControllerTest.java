package com.assethub.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

import com.assethub.support.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SettingsControllerTest {

	private static final String DEFAULTS = "{\"companyName\":\"AssetHub\",\"tagFormat\":\"{PREFIX}-{NNNNN}\",\"defaultLanguage\":\"id\"}";

	@Autowired MockMvc mvc;

	@Test
	void adminChangesNameFormatAndLanguageAndEveryoneReadsThem() throws Exception {
		try {
			mvc.perform(get("/api/v1/settings").with(user("employee")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.tagFormat").value("{PREFIX}-{NNNNN}"))
				.andExpect(jsonPath("$.hasLogo").value(false));
			save("finance", DEFAULTS).andExpect(status().isForbidden());
			save("admin", DEFAULTS.replace("{PREFIX}-{NNNNN}", "{PREFIX}{NNNNN}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_TAG_FORMAT"));
			save("admin", DEFAULTS.replace("\"id\"", "\"fr\"")).andExpect(status().isBadRequest());

			save("admin", "{\"companyName\":\" PT Contoh Indonesia \",\"tagFormat\":\"{PREFIX}.{YYYY}.{NNNN}\",\"defaultLanguage\":\"en\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.companyName").value("PT Contoh Indonesia"))
				.andExpect(jsonPath("$.defaultLanguage").value("en"));

			var prefix = "ST" + System.nanoTime() % 100_000_000L;
			long category = id(mvc.perform(post("/api/v1/categories").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"group\":\"IT\",\"fields\":{\"code\":\"%s\",\"name\":\"%s\",\"tagPrefix\":\"%s\",\"depreciation\":{}}}"
						.formatted(prefix, prefix, prefix))).andExpect(status().isCreated()));
			var json = mvc.perform(post("/api/v1/assets").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"categoryId\":%d,\"name\":\"Laptop\",\"condition\":\"GOOD\"}".formatted(category)))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
			String tag = JsonPath.read(json, "$.tag");
			assertThat(tag).matches(prefix + "\\.20\\d\\d\\.0001");

			var pdf = mvc.perform(post("/api/v1/labels").with(user("admin")).contentType(MediaType.APPLICATION_JSON)
					.content("{\"tags\":[\"%s\"]}".formatted(tag)))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
			try (var doc = Loader.loadPDF(pdf)) {
				assertThat(new PDFTextStripper().getText(doc)).contains("PT Contoh Indonesia");
			}
		}
		finally {
			save("admin", DEFAULTS).andExpect(status().isOk());
		}
	}

	@Test
	void logoIsAPngOrJpegOfAtMost512Kb() throws Exception {
		try {
			logo("admin", "logo.svg", "<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes())
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_LOGO"));
			logo("admin", "big.png", new byte[600 * 1024])
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("LOGO_TOO_LARGE"));
			logo("ga-asset-manager", "logo.png", png()).andExpect(status().isForbidden());
			logo("admin", "logo.png", png()).andExpect(status().isOk()).andExpect(jsonPath("$.hasLogo").value(true));

			mvc.perform(get("/api/v1/settings/logo").with(user("employee")))
				.andExpect(status().isOk())
				.andExpect(content().contentType(MediaType.IMAGE_PNG))
				.andExpect(content().bytes(png()));
			mvc.perform(delete("/api/v1/settings/logo").with(user("admin")))
				.andExpect(status().isOk()).andExpect(jsonPath("$.hasLogo").value(false));
			mvc.perform(get("/api/v1/settings/logo").with(user("admin"))).andExpect(status().isNotFound());
		}
		finally {
			mvc.perform(delete("/api/v1/settings/logo").with(user("admin"))).andExpect(status().isOk());
		}
	}

	private ResultActions save(String role, String body) throws Exception {
		return mvc.perform(put("/api/v1/settings").with(user(role)).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions logo(String role, String name, byte[] bytes) throws Exception {
		return mvc.perform(multipart(HttpMethod.PUT, "/api/v1/settings/logo")
			.file(new MockMultipartFile("file", name, "application/octet-stream", bytes))
			.with(user(role)));
	}

	private static byte[] png() throws Exception {
		var out = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png", out);
		return out.toByteArray();
	}

	private static long id(ResultActions result) throws Exception {
		return ((Number) JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private static RequestPostProcessor user(String role) {
		return jwt().jwt(j -> j.claim("preferred_username", role).claim("realm_access", Map.of("roles", List.of(role))));
	}

}
