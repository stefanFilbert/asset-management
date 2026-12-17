package com.assethub.handover;

import static com.assethub.shared.jooq.Tables.AUDIT_LOG;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import javax.imageio.ImageIO;

import com.assethub.category.AssetGroup;
import com.assethub.handover.internal.HandoverService;
import com.assethub.support.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import org.hamcrest.Matchers;
import org.jooq.DSLContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class SignControllerTest {

	private static final AtomicInteger SEQ = new AtomicInteger();

	@MockitoBean JavaMailSender mail;

	@Autowired MockMvc mvc;

	@Autowired DSLContext dsl;

	@Autowired HandoverService handovers;

	@Autowired PlatformTransactionManager transactions;

	@AfterEach
	void signOut() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void onlyTheReceiverSignsOnceAndTheStoredPdfMatchesItsHash() throws Exception {
		var waiting = waitingBast();
		var receiver = employee(waiting.email);

		mvc.perform(get("/api/v1/sign/" + waiting.token).with(employee("someone-else@example.com")))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("NOT_RECEIVER"));
		mvc.perform(get("/api/v1/sign/not-a-token").with(receiver)).andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/sign/" + waiting.token).with(receiver))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WAITING"))
			.andExpect(jsonPath("$.number").value(Matchers.matchesPattern("BAST/IT/\\d{4}/\\d{2}/\\d{4}")))
			.andExpect(jsonPath("$.content.assetTag").value("TAG-1"));
		mvc.perform(post("/api/v1/sign/" + waiting.token).with(receiver).contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SIGNATURE_REQUIRED"));
		mvc.perform(post("/api/v1/sign/" + waiting.token).with(receiver).contentType(MediaType.APPLICATION_JSON)
				.content("{\"signature\":\"data:image/png;base64,bm90IGEgcG5n\"}"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_SIGNATURE"));

		var signed = mvc.perform(post("/api/v1/sign/" + waiting.token).with(receiver).contentType(MediaType.APPLICATION_JSON)
				.content("{\"signature\":\"" + png() + "\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SIGNED"))
			.andReturn().getResponse().getContentAsString();
		mvc.perform(post("/api/v1/sign/" + waiting.token).with(receiver).contentType(MediaType.APPLICATION_JSON)
				.content("{\"typedName\":\"Again\"}"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_WAITING"));

		var pdf = mvc.perform(get("/api/v1/sign/" + waiting.token + "/pdf").with(receiver)).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsByteArray();
		assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf)))
			.isEqualTo(JsonPath.read(signed, "$.sha256"));
		var staffPdf = mvc.perform(get("/api/v1/handovers/" + waiting.id + "/pdf").with(staff("it-asset-manager")))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		assertThat(staffPdf).isEqualTo(pdf);
		mvc.perform(get("/api/v1/handovers/" + waiting.id + "/pdf").with(staff("ga-asset-manager"))).andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/handovers/" + waiting.id + "/pdf").with(staff("employee"))).andExpect(status().isForbidden());

		assertThat(dsl.fetchCount(AUDIT_LOG, AUDIT_LOG.ACTION.eq("SIGN").and(AUDIT_LOG.ENTITY_ID.eq(String.valueOf(waiting.assetId)))))
			.isEqualTo(1);
		var evidence = dsl.resultQuery("SELECT evidence->>'method', evidence->>'email', evidence->>'ip' FROM handover_document WHERE id = ?",
				waiting.id).fetchOne();
		assertThat(evidence.get(0)).isEqualTo("DRAWN");
		assertThat(evidence.get(1)).isEqualTo(waiting.email);
		assertThat((String) evidence.get(2)).isNotBlank();
	}

	@Test
	void theReceiverSignsInTheAppEvenAfterTheLinkExpired() throws Exception {
		var waiting = waitingBast();
		var receiver = employee(waiting.email);
		dsl.execute("UPDATE handover_document SET token_expires_at = now() - interval '1 day' WHERE id = ?", waiting.id);

		mvc.perform(get("/api/v1/me/handovers/" + waiting.id).with(employee("someone-else@example.com")))
			.andExpect(status().isNotFound());
		mvc.perform(post("/api/v1/me/handovers/" + waiting.id).with(employee("someone-else@example.com"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"typedName\":\"Not Me\"}"))
			.andExpect(status().isNotFound());
		mvc.perform(post("/api/v1/sign/" + waiting.token).with(receiver).contentType(MediaType.APPLICATION_JSON)
				.content("{\"typedName\":\"Receiver\"}"))
			.andExpect(status().isGone()).andExpect(jsonPath("$.code").value("LINK_EXPIRED"));

		mvc.perform(get("/api/v1/me/handovers/" + waiting.id).with(receiver))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("WAITING"))
			.andExpect(jsonPath("$.expired").value(false));
		mvc.perform(get("/api/v1/me/handovers/" + waiting.id + "/pdf").with(receiver)).andExpect(status().isOk());
		mvc.perform(post("/api/v1/me/handovers/" + waiting.id).with(receiver).contentType(MediaType.APPLICATION_JSON)
				.content("{\"typedName\":\"Receiver\"}"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SIGNED"));
		mvc.perform(post("/api/v1/me/handovers/" + waiting.id).with(receiver).contentType(MediaType.APPLICATION_JSON)
				.content("{\"typedName\":\"Receiver\"}"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_WAITING"));

		var evidence = dsl.resultQuery("SELECT evidence->>'method', evidence->>'channel' FROM handover_document WHERE id = ?", waiting.id)
			.fetchOne();
		assertThat(evidence.get(0)).isEqualTo("TYPED");
		assertThat(evidence.get(1)).isEqualTo("APP");
	}

	@Test
	void signingRequestsAreRateLimitedPerUser() throws Exception {
		var someone = employee("busy-" + SEQ.incrementAndGet() + "@example.com");
		for (int i = 0; i < 30; i++) {
			mvc.perform(get("/api/v1/sign/nothing").with(someone)).andExpect(status().isNotFound());
		}
		mvc.perform(get("/api/v1/sign/nothing").with(someone)).andExpect(status().isTooManyRequests());
	}

	private record Waiting(long id, long assetId, String email, String token) {
	}

	/** A check-out BAST for a new employee, and the token from the email it sent. */
	private Waiting waitingBast() throws Exception {
		int n = SEQ.incrementAndGet();
		var email = "receiver-" + n + "@example.com";
		long employeeId = id(mvc.perform(post("/api/v1/employees").with(staff("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"Receiver %d\",\"email\":\"%s\",\"status\":\"ACTIVE\"}".formatted(n, email)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
		long categoryId = id(mvc.perform(post("/api/v1/categories").with(staff("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"group\":\"IT\",\"fields\":{\"code\":\"S%d\",\"name\":\"Sign %d\",\"tagPrefix\":\"S%d\",\"depreciation\":{}}}".formatted(n, n, n)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
		long assetId = id(mvc.perform(post("/api/v1/assets").with(staff("admin")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"categoryId\":%d,\"name\":\"Laptop\",\"condition\":\"GOOD\"}".formatted(categoryId)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());

		var jwt = Jwt.withTokenValue("t").header("alg", "none").subject("staff").issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60))
			.claim("preferred_username", "it-asset-manager").claim("name", "Budi IT")
			.claim("realm_access", Map.of("roles", List.of("it-asset-manager"))).build();
		SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
		var bast = new Bast(AssetGroup.IT, assetId, "TAG-1", "Laptop", "Dell", "Latitude 5440", "SN1", "GOOD", "Charger", null,
				"Budi IT", "Receiver " + n, "Jakarta", null);
		long id = new TransactionTemplate(transactions).execute(s -> handovers.requestSignature(bast, employeeId));
		SecurityContextHolder.clearContext();

		var sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(mail, atLeastOnce()).send(sent.capture());
		var message = sent.getAllValues().getLast();
		assertThat(message.getTo()).containsExactly(email);
		var token = message.getText().replaceAll("(?s).*?/sign/([A-Za-z0-9_-]+).*", "$1");
		return new Waiting(id, assetId, email, token);
	}

	private static long id(String json) {
		return ((Number) JsonPath.read(json, "$.id")).longValue();
	}

	private static String png() throws Exception {
		var image = new BufferedImage(300, 100, BufferedImage.TYPE_INT_ARGB);
		var g = image.createGraphics();
		g.drawLine(10, 50, 290, 50);
		g.dispose();
		var out = new ByteArrayOutputStream();
		ImageIO.write(image, "png", out);
		return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
	}

	private static RequestPostProcessor employee(String email) {
		return jwt().jwt(j -> j.subject("sub-" + email).claim("preferred_username", email).claim("email", email)
			.claim("email_verified", true).claim("realm_access", Map.of("roles", List.of("employee"))));
	}

	private static RequestPostProcessor staff(String role) {
		return jwt().jwt(j -> j.claim("preferred_username", role).claim("realm_access", Map.of("roles", List.of(role))));
	}

}
