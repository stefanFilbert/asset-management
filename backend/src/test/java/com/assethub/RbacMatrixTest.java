package com.assethub;

import static com.assethub.access.Permission.ASSET_CHECKOUT;
import static com.assethub.access.Permission.ASSET_COST_VIEW;
import static com.assethub.access.Permission.ASSET_EDIT;
import static com.assethub.access.Permission.ASSET_IMPORT;
import static com.assethub.access.Permission.ASSET_VIEW;
import static com.assethub.access.Permission.CATEGORY_DEPRECIATION_EDIT;
import static com.assethub.access.Permission.CATEGORY_MANAGE;
import static com.assethub.access.Permission.DEPARTMENT_COST_CENTRE_EDIT;
import static com.assethub.access.Permission.DEPRECIATION_MANAGE;
import static com.assethub.access.Permission.DEPRECIATION_VIEW;
import static com.assethub.access.Permission.LABEL_PRINT;
import static com.assethub.access.Permission.LOCATION_MANAGE;
import static com.assethub.access.Permission.OPNAME_MANAGE;
import static com.assethub.access.Permission.OPNAME_SCAN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.assethub.access.Permission;
import com.assethub.access.Roles;
import com.assethub.support.TestcontainersConfiguration;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * Every endpoint against every role (NFR-MNT-03, SRS §10 criterion 1). A role without the endpoint's permission
 * gets 403 whatever it sends; a role with it never gets 401, 403 or a server error, even for nonsense input.
 * Department and type scopes are tested in each module's own tests.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
class RbacMatrixTest {

	/** The default matrix seeded by V002 and V016, scopes left out. Change it together with those migrations. */
	static final Map<String, Set<Permission>> DEFAULT_MATRIX = Map.of(
			"admin", EnumSet.allOf(Permission.class),
			"it-asset-manager", EnumSet.of(ASSET_VIEW, ASSET_EDIT, ASSET_COST_VIEW, ASSET_IMPORT, ASSET_CHECKOUT, LABEL_PRINT,
					CATEGORY_MANAGE, OPNAME_MANAGE, OPNAME_SCAN),
			"ga-asset-manager", EnumSet.of(ASSET_VIEW, ASSET_EDIT, ASSET_COST_VIEW, ASSET_IMPORT, ASSET_CHECKOUT, LABEL_PRINT,
					CATEGORY_MANAGE, OPNAME_MANAGE, OPNAME_SCAN, LOCATION_MANAGE),
			"finance", EnumSet.of(ASSET_VIEW, ASSET_COST_VIEW, CATEGORY_DEPRECIATION_EDIT, DEPARTMENT_COST_CENTRE_EDIT,
					DEPRECIATION_VIEW, DEPRECIATION_MANAGE),
			"department-head", EnumSet.of(ASSET_VIEW),
			"employee", EnumSet.of(ASSET_VIEW),
			"auditor", EnumSet.of(OPNAME_SCAN));

	/** Endpoints any signed-in user may call, and why that is safe. Every other endpoint needs a permission. */
	static final Map<String, String> SIGNED_IN = Map.ofEntries(
			Map.entry("GET /api/v1/me", "own profile and effective permissions"),
			Map.entry("GET /api/v1/me/assets", "only the caller's own assets"),
			Map.entry("GET /api/v1/me/handovers/{id}", "only the receiver's own BAST, 404 for anyone else"),
			Map.entry("GET /api/v1/me/handovers/{id}/pdf", "only the receiver's own BAST, 404 for anyone else"),
			Map.entry("POST /api/v1/me/handovers/{id}", "only the receiver's own BAST, 404 for anyone else"),
			Map.entry("GET /api/v1/sign/{token}", "the emailed link is the credential; only its receiver may open it"),
			Map.entry("GET /api/v1/sign/{token}/pdf", "the emailed link is the credential; only its receiver may open it"),
			Map.entry("POST /api/v1/sign/{token}", "the emailed link is the credential; only its receiver may sign"),
			Map.entry("GET /api/v1/categories", "reference data for forms and filters"),
			Map.entry("GET /api/v1/categories/{id}", "reference data for forms and filters"),
			Map.entry("GET /api/v1/departments", "reference data for forms and filters"),
			Map.entry("GET /api/v1/locations", "reference data for forms and filters"),
			Map.entry("GET /api/v1/settings", "company name, tag format and language for every page"),
			Map.entry("GET /api/v1/settings/logo", "company logo for every page"));

	/** A signed-in user with no AssetHub role, e.g. someone federated from Entra ID but not yet given one. */
	static final String NO_ROLE = "(no role)";

	private static final Pattern RULE = Pattern.compile("@access\\.can\\('([A-Z_]+)'\\)");

	private static final Pattern RULES = Pattern.compile("@access\\.can\\('[A-Z_]+'\\)( or @access\\.can\\('[A-Z_]+'\\))*");

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings;

	@Test
	void theDatabaseHoldsTheDefaultMatrix() {
		Map<String, Set<String>> seeded = new TreeMap<>();
		jdbc.query("SELECT role, permission FROM role_permission WHERE role = ANY (?)",
				rs -> { seeded.computeIfAbsent(rs.getString(1), r -> new TreeSet<>()).add(rs.getString(2)); },
				(Object) Roles.ALL.toArray(String[]::new));
		Map<String, Set<String>> expected = new TreeMap<>();
		DEFAULT_MATRIX.forEach((role, permissions) -> expected.put(role, new TreeSet<>(permissions.stream().map(Enum::name).toList())));

		assertThat(seeded).isEqualTo(expected);
		assertThat(DEFAULT_MATRIX.keySet()).containsExactlyInAnyOrderElementsOf(Roles.ALL);
	}

	@Test
	void everyEndpointHasARule() {
		var endpoints = endpoints();
		var unguarded = endpoints.stream().filter(e -> e.permissions == null).map(Endpoint::key).toList();
		assertThat(unguarded).as("endpoints without @PreAuthorize must be listed in SIGNED_IN with the reason")
			.containsExactlyInAnyOrderElementsOf(SIGNED_IN.keySet());
		assertThat(endpoints).hasSizeGreaterThan(60);
	}

	@TestFactory
	Stream<DynamicTest> everyRoleOnEveryEndpoint() {
		return endpoints().stream().map(e -> DynamicTest.dynamicTest(e.key(), () -> {
			var failures = new ArrayList<String>();

			int anonymous = mvc.perform(request(e)).andReturn().getResponse().getStatus();
			if (anonymous != 401) failures.add("anonymous: " + anonymous + ", expected 401");

			for (var role : roles()) {
				var request = request(e).with(jwt().jwt(j -> j.subject("rbac-" + role)
					.claim("realm_access", Map.of("roles", role.equals(NO_ROLE) ? List.of() : List.of(role)))));
				int status = mvc.perform(request).andReturn().getResponse().getStatus();
				boolean allowed = e.permissions == null || !Collections.disjoint(e.permissions, DEFAULT_MATRIX.getOrDefault(role, Set.of()));
				if (allowed && (status == 401 || status == 403 || status >= 500)) {
					failures.add(role + ": " + status + ", expected the request to get past the permission check");
				}
				if (!allowed && status != 403) failures.add(role + ": " + status + ", expected 403");
			}
			assertThat(failures).as(e.key() + " needs " + (e.permissions == null ? "a signed-in user" : e.permissions)).isEmpty();
		}));
	}

	private static List<String> roles() {
		var roles = new ArrayList<>(Roles.ALL);
		roles.add(NO_ROLE);
		return roles;
	}

	/** Path variables get values that match nothing, bodies are empty: the permission check must come first. */
	private static AbstractMockHttpServletRequestBuilder<?> request(Endpoint e) {
		var path = new StringBuilder();
		Matcher m = Pattern.compile("\\{(\\w+)}").matcher(e.path);
		while (m.find()) {
			String value = switch (m.group(1)) {
				case "id", "scanId", "locationId" -> "987654321";
				case "tag" -> "NOPE-00000";
				case "period" -> "not-a-month";
				default -> "nope";
			};
			m.appendReplacement(path, value);
		}
		m.appendTail(path);

		if (e.multipart) {
			return MockMvcRequestBuilders.multipart(HttpMethod.valueOf(e.method), path.toString());
		}
		var request = MockMvcRequestBuilders.request(HttpMethod.valueOf(e.method), path.toString());
		if (e.method.equals("POST") || e.method.equals("PUT")) {
			request.contentType(MediaType.APPLICATION_JSON).content("{}");
		}
		return request;
	}

	private List<Endpoint> endpoints() {
		var endpoints = new ArrayList<Endpoint>();
		for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : mappings.getHandlerMethods().entrySet()) {
			RequestMappingInfo info = entry.getKey();
			HandlerMethod handler = entry.getValue();
			for (String path : info.getPatternValues()) {
				if (!path.startsWith("/api/v1/") || path.startsWith("/api/v1/docs") || path.startsWith("/api/v1/openapi")) continue;
				boolean multipart = info.getConsumesCondition().getConsumableMediaTypes().contains(MediaType.MULTIPART_FORM_DATA);
				for (var method : info.getMethodsCondition().getMethods()) {
					endpoints.add(new Endpoint(method.name(), path, multipart, permissions(handler)));
				}
			}
		}
		endpoints.sort(Comparator.comparing(Endpoint::path).thenComparing(Endpoint::method));
		return endpoints;
	}

	/** The permissions an endpoint accepts (any one of them), or null without {@code @PreAuthorize}. */
	private static Set<Permission> permissions(HandlerMethod handler) {
		var rule = AnnotatedElementUtils.findMergedAnnotation(handler.getMethod(), PreAuthorize.class);
		if (rule == null) rule = AnnotatedElementUtils.findMergedAnnotation(handler.getBeanType(), PreAuthorize.class);
		if (rule == null) return null;
		assertThat(rule.value()).as("rule on " + handler + "; extend RbacMatrixTest for other expressions").matches(RULES);
		var permissions = EnumSet.noneOf(Permission.class);
		RULE.matcher(rule.value()).results().forEach(r -> permissions.add(Permission.valueOf(r.group(1))));
		return permissions;
	}

	record Endpoint(String method, String path, boolean multipart, Set<Permission> permissions) {

		String key() {
			return method + " " + path;
		}

	}

}
