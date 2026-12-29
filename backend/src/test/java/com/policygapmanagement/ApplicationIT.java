package com.policygapmanagement;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/** Starts the whole application against the local PostgreSQL container. Only reads data. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
class ApplicationIT {

	private static final String RESTRICTED_ROLE = """
			select not (rolsuper or rolcreatedb or rolcreaterole or rolreplication or rolbypassrls)
			from pg_roles where rolname = ?""";

	@LocalServerPort
	private int port;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private Flyway flyway;

	@Autowired
	private ApplicationContext context;

	@Test
	void healthIsUpWithoutDetails() throws Exception {
		HttpResponse<String> response = get("/actuator/health");
		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("\"status\":\"UP\"").doesNotContain("components", "details", "PostgreSQL");
	}

	@Test
	void otherEndpointsAreProtected() throws Exception {
		for (String path : new String[] { "/", "/api/v1/reviews", "/logout", "/actuator", "/actuator/env", "/actuator/health/db" }) {
			assertThat(get(path).statusCode()).as(path).isEqualTo(401);
		}
	}

	@Test
	void onlyTheOfficerTableProvidesUsers() {
		assertThat(context.getBeanNamesForType(UserDetailsService.class)).containsExactly("officerDetailsService");
	}

	/** Reads the sign-in state only. It never tries to sign in to the local database. */
	@Test
	void localSessionCookieWorksOverHttp() throws Exception {
		HttpResponse<String> response = get("/api/v1/session");
		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.headers().firstValue("Set-Cookie").orElseThrow()).contains("HttpOnly", "SameSite=Strict")
			.doesNotContain("Secure");
	}

	@Test
	void runtimeAccountIsRestricted() {
		assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo("policygap_app");
		assertThat(jdbc.queryForObject(RESTRICTED_ROLE, Boolean.class, "policygap_app")).isTrue();
		assertThat(jdbc.queryForObject("select has_schema_privilege('public', 'CREATE')", Boolean.class)).isFalse();
		assertThat(jdbc.queryForObject("select current_setting('TimeZone')", String.class)).isEqualTo("UTC");
	}

	@Test
	void flywayUsesTheMigrationAccount() {
		assertThat(jdbc.queryForObject(RESTRICTED_ROLE, Boolean.class, "policygap_migrator")).isTrue();
		assertThat(jdbc.queryForObject("select tableowner from pg_tables where tablename = 'flyway_schema_history'",
				String.class))
			.isEqualTo("policygap_migrator");
		assertThat(jdbc.queryForObject(
				"select has_table_privilege('flyway_schema_history', 'SELECT, INSERT, UPDATE, DELETE')", Boolean.class))
			.isFalse();
		assertThat(flyway.info().pending()).isEmpty();
	}

	private HttpResponse<String> get(String path) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).build();
		return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
	}

}
