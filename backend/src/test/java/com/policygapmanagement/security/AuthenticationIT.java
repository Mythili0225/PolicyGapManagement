package com.policygapmanagement.security;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.apache.catalina.Context;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.tomcat.TomcatWebServer;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.policygapmanagement.TemporaryDatabase;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Signs in over HTTP with test accounts in a temporary database. Runs without the local profile, so the
 * production cookie settings apply.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@DirtiesContext
@ExtendWith(OutputCaptureExtension.class)
class AuthenticationIT {

	private static final String SESSION = "/api/v1/session";

	private static final String PASSWORD = UUID.randomUUID().toString();

	private static final HttpClient HTTP = HttpClient.newHttpClient();

	private static TemporaryDatabase database;

	@Autowired
	private ServletWebServerApplicationContext server;

	@Autowired
	private PasswordEncoder passwordEncoder;

	private JdbcTemplate owner;

	private String hash;

	@BeforeAll
	static void createDatabase() throws Exception {
		if (database == null) {
			database = new TemporaryDatabase();
		}
	}

	@DynamicPropertySource
	static void useTemporaryDatabase(DynamicPropertyRegistry registry) throws Exception {
		createDatabase();
		registry.add("DB_URL", database::url);
		registry.add("DB_APP_USERNAME", () -> "policygap_app");
		registry.add("DB_APP_PASSWORD", () -> database.appPassword);
		registry.add("DB_MIGRATION_USERNAME", () -> "policygap_migrator");
		registry.add("DB_MIGRATION_PASSWORD", () -> database.migrationPassword);
	}

	@AfterAll
	static void removeDatabase() {
		database.close();
	}

	@BeforeEach
	void createAccounts() {
		owner = new JdbcTemplate(database.owner());
		owner.execute("truncate officer cascade");
		hash = passwordEncoder.encode(PASSWORD);
		account("test_officer", "Test Officer", "試験 担当", true);
		account("inactive_officer", "Inactive", null, false);
	}

	private void account(String loginName, String name, String nameJa, boolean active) {
		owner.update("""
				insert into officer (login_name, officer_name, officer_name_ja, password_hash, role, active)
				values (?, ?, ?, ?, 'SECURITY_OFFICER', ?)""", loginName, name, nameJa, hash, active);
	}

	// Sign-in

	@Test
	void signsInAndStaysSignedIn() throws Exception {
		Browser browser = new Browser();
		JsonNode before = browser.open();
		assertThat(before.propertyNames()).containsExactly("signedIn", "csrfToken");
		assertThat(before.get("signedIn").asBoolean()).isFalse();

		HttpResponse<String> response = browser.login("  test_officer ", PASSWORD);
		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode login = json(response);
		assertThat(login.propertyNames()).containsExactlyInAnyOrder("officer", "csrfToken");
		JsonNode officer = login.get("officer");
		assertThat(officer.propertyNames()).containsExactlyInAnyOrder("officerId", "role", "name");
		assertThat(officer.get("officerId").asLong()).isEqualTo(officerId("test_officer"));
		assertThat(officer.get("role").asString()).isEqualTo("SECURITY_OFFICER");
		assertThat(officer.get("name").toString()).isEqualTo("{\"en\":\"Test Officer\",\"ja\":\"試験 担当\"}");
		assertThat(response.body()).doesNotContain(PASSWORD, hash, "bcrypt", "password");

		for (int i = 0; i < 2; i++) {
			JsonNode current = browser.open();
			assertThat(current.get("signedIn").asBoolean()).isTrue();
			assertThat(current.get("officer")).isEqualTo(officer);
			assertThat(current.toString()).doesNotContain(hash, "bcrypt", "password");
		}
		// Past the access rules. The endpoint itself does not exist yet.
		assertError(browser.send("GET", "/api/v1/unknown", null), 404, "MISSING", "M03");
	}

	@Test
	void missingTranslationFallsBack() throws Exception {
		owner.update("update officer set officer_name_ja = null");
		Browser browser = signedIn();
		assertThat(browser.open().at("/officer/name/ja").asString()).isEqualTo("Test Officer");
	}

	static Stream<Arguments> rejectedCredentials() {
		return Stream.of(Arguments.of("test_officer", "wrong"), Arguments.of("test_officer", PASSWORD + " "),
				Arguments.of("test_officer", "x".repeat(500)), Arguments.of("nobody", PASSWORD),
				Arguments.of("TEST_OFFICER", PASSWORD), Arguments.of("inactive_officer", PASSWORD),
				Arguments.of("", ""), Arguments.of("  ", PASSWORD), Arguments.of("test_officer", ""),
				Arguments.of(null, null), Arguments.of("test_officer\0", PASSWORD),
				Arguments.of("n".repeat(5000), PASSWORD));
	}

	/** The answer never tells why, so it cannot reveal which accounts exist. */
	@ParameterizedTest
	@MethodSource("rejectedCredentials")
	void rejectsEveryOtherCredentialAlike(String loginName, String password) throws Exception {
		Browser browser = new Browser();
		browser.open();
		assertError(browser.login(loginName, password), 401, "AUTH", "M01");
		assertThat(browser.open().get("signedIn").asBoolean()).isFalse();
		assertError(browser.send("GET", "/api/v1/reviews", null), 401, "AUTH", "M01");
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "{", "[]", "null", "{\"loginName\": {}}" })
	void rejectsAnUnreadableRequest(String body) throws Exception {
		Browser browser = new Browser();
		browser.open();
		assertError(browser.send("POST", SESSION, body), 422, "REQUEST", "M06");
	}

	@Test
	void rejectsAFormInsteadOfJson() throws Exception {
		Browser browser = new Browser();
		browser.open();
		browser.contentType = "application/x-www-form-urlencoded";
		assertError(browser.send("POST", SESSION, "loginName=test_officer&password=" + PASSWORD), 422, "REQUEST", "M06");
	}

	// CSRF

	@Test
	void signInNeedsAValidCsrfToken() throws Exception {
		Browser browser = new Browser();
		browser.open();
		String valid = browser.csrfToken;
		for (String token : new String[] { null, "invalid", new Browser().open().get("csrfToken").asString() }) {
			browser.csrfToken = token;
			assertError(browser.login("test_officer", PASSWORD), 403, "DENIED", "M02");
		}
		browser.csrfToken = valid;
		assertThat(browser.login("test_officer", PASSWORD).statusCode()).isEqualTo(200);
	}

	@Test
	void signOutNeedsTheTokenIssuedAtSignIn() throws Exception {
		Browser browser = new Browser();
		browser.open();
		String beforeSignIn = browser.csrfToken;
		browser.csrfToken = json(browser.login("test_officer", PASSWORD)).get("csrfToken").asString();
		String issued = browser.csrfToken;
		for (String token : new String[] { null, "invalid", beforeSignIn }) {
			browser.csrfToken = token;
			assertError(browser.send("DELETE", SESSION, null), 403, "DENIED", "M02");
		}
		assertThat(browser.open().get("signedIn").asBoolean()).isTrue();
		browser.csrfToken = issued;
		assertThat(browser.send("DELETE", SESSION, null).statusCode()).isEqualTo(204);
	}

	// Session

	@Test
	void signInReplacesTheSessionId() throws Exception {
		Browser browser = new Browser();
		browser.open();
		Browser attacker = new Browser();
		attacker.sessionId = browser.sessionId;
		assertThat(browser.login("test_officer", PASSWORD).statusCode()).isEqualTo(200);
		assertThat(browser.sessionId).isNotEqualTo(attacker.sessionId);
		assertThat(attacker.open().get("signedIn").asBoolean()).isFalse();
	}

	@Test
	void cookieIsProtected() throws Exception {
		String cookie = new Browser().send("GET", SESSION, null).headers().firstValue("Set-Cookie").orElseThrow();
		assertThat(cookie).contains("HttpOnly", "Secure", "SameSite=Strict").doesNotContain("Max-Age", "Expires");
		assertThat(tomcat().getSessionTimeout()).isEqualTo(30);
	}

	@Test
	void signOutEndsTheSession() throws Exception {
		Browser browser = signedIn();
		Browser copy = new Browser();
		copy.sessionId = browser.sessionId;
		HttpResponse<String> response = browser.send("DELETE", SESSION, null);
		assertThat(response.statusCode()).isEqualTo(204);
		assertThat(response.body()).isEmpty();

		assertError(copy.send("GET", "/api/v1/reviews", null), 401, "AUTH", "M01");
		assertThat(copy.open().get("signedIn").asBoolean()).isFalse();
		// The next read supplies a token for signing in again.
		assertThat(browser.open().get("signedIn").asBoolean()).isFalse();
		assertThat(browser.login("test_officer", PASSWORD).statusCode()).isEqualTo(200);
	}

	@Test
	void expiredSessionIsReportedAsSignedOut() throws Exception {
		Browser browser = signedIn();
		tomcat().getManager().findSession(browser.sessionId).setMaxInactiveInterval(1);
		Thread.sleep(2100);
		// The CSRF token is gone as well, but the answer must still be to sign in again.
		assertError(browser.send("DELETE", SESSION, null), 401, "AUTH", "M01");
		assertError(browser.send("GET", "/api/v1/reviews", null), 401, "AUTH", "M01");
		assertThat(browser.open().get("signedIn").asBoolean()).isFalse();
	}

	@Test
	void deactivatedAccountIsSignedOut() throws Exception {
		Browser browser = signedIn();
		owner.update("update officer set active = false");
		JsonNode current = browser.open();
		assertThat(current.propertyNames()).containsExactly("signedIn", "csrfToken");
		assertThat(current.get("signedIn").asBoolean()).isFalse();
		assertError(browser.send("GET", "/api/v1/reviews", null), 401, "AUTH", "M01");
	}

	// Access without sign-in

	@Test
	void protectedApisAnswerWithJsonOnly() throws Exception {
		Browser browser = new Browser();
		for (String path : new String[] { "/api/v1/reviews", "/api/v1/evidence/1", "/login", "/logout" }) {
			HttpResponse<String> response = browser.send("GET", path, null);
			assertError(response, 401, "AUTH", "M01");
			assertThat(response.headers().firstValue("Location")).isEmpty();
			assertThat(response.headers().firstValue("Set-Cookie")).as("no session for a rejected request").isEmpty();
			assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
		}
		assertThat(browser.send("GET", "/actuator/health", null).statusCode()).isEqualTo(200);
	}

	// Logging

	@Test
	void securityLogHasEventsButNoSecrets(CapturedOutput output) throws Exception {
		Browser browser = new Browser();
		browser.open();
		String firstSession = browser.sessionId;
		browser.login("test_officer", "wrong-" + PASSWORD);
		// Typed into the wrong field.
		browser.login("typed-" + PASSWORD, "x");
		HttpResponse<String> response = browser.login("test_officer", PASSWORD);
		browser.csrfToken = json(response).get("csrfToken").asString();
		browser.send("DELETE", SESSION, null);

		long id = officerId("test_officer");
		assertThat(output).contains("event=SIGN_IN outcome=FAILURE officer=" + id + " ",
				"event=SIGN_IN outcome=FAILURE officer=unknown ", "event=SIGN_IN outcome=SUCCESS officer=" + id + " ",
				"event=SIGN_OUT outcome=SUCCESS officer=" + id + " ");
		assertThat(output).doesNotContain(PASSWORD, hash, firstSession, browser.sessionId, browser.csrfToken);
		assertThat(owner.queryForObject("select count(*) from audit_event", Integer.class)).isZero();
	}

	@Test
	void errorCanBeFoundInTheLog(CapturedOutput output) throws Exception {
		String traceId = json(new Browser().send("GET", "/api/v1/reviews", null)).get("traceId").asString();
		assertThat(output.getOut().lines().filter(line -> line.contains(traceId))).singleElement()
			.asString()
			.contains("code=AUTH route=GET /api/v1/reviews");
	}

	private Browser signedIn() throws Exception {
		Browser browser = new Browser();
		browser.open();
		HttpResponse<String> response = browser.login("test_officer", PASSWORD);
		assertThat(response.statusCode()).isEqualTo(200);
		browser.csrfToken = json(response).get("csrfToken").asString();
		return browser;
	}

	private long officerId(String loginName) {
		return owner.queryForObject("select officer_id from officer where login_name = ?", Long.class, loginName);
	}

	private Context tomcat() {
		return (Context) ((TomcatWebServer) server.getWebServer()).getTomcat().getHost().findChildren()[0];
	}

	private static JsonNode json(HttpResponse<String> response) {
		return JsonMapper.shared().readTree(response.body());
	}

	private static void assertError(HttpResponse<String> response, int status, String code, String messageKey) {
		assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
		assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/json");
		JsonNode error = json(response);
		assertThat(error.propertyNames()).containsExactlyInAnyOrder("code", "messageKey", "traceId");
		assertThat(error.get("code").asString()).isEqualTo(code);
		assertThat(error.get("messageKey").asString()).isEqualTo(messageKey);
		assertThat(error.get("traceId").asString()).isNotBlank();
	}

	/** Keeps the cookie itself, because Java would not send a Secure cookie over HTTP. */
	private final class Browser {

		private String sessionId;

		private String csrfToken;

		private String contentType = "application/json";

		/** Reads the sign-in state and keeps its CSRF token, like the page does when it loads. */
		JsonNode open() throws Exception {
			HttpResponse<String> response = send("GET", SESSION, null);
			assertThat(response.statusCode()).isEqualTo(200);
			JsonNode state = json(response);
			csrfToken = state.get("csrfToken").asString();
			return state;
		}

		HttpResponse<String> login(String loginName, String password) throws Exception {
			Map<String, String> body = new java.util.HashMap<>();
			body.put("loginName", loginName);
			body.put("password", password);
			return send("POST", SESSION, JsonMapper.shared().writeValueAsString(body));
		}

		HttpResponse<String> send(String method, String path, String body) throws Exception {
			HttpRequest.Builder request = HttpRequest
				.newBuilder(URI.create("http://127.0.0.1:" + server.getWebServer().getPort() + path))
				.header("Accept", "text/html, application/json;q=0.5")
				.method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body));
			if (body != null) {
				request.header("Content-Type", contentType);
			}
			if (sessionId != null) {
				request.header("Cookie", "JSESSIONID=" + sessionId);
			}
			if (csrfToken != null) {
				request.header("X-CSRF-TOKEN", csrfToken);
			}
			HttpResponse<String> response = HTTP.send(request.build(), BodyHandlers.ofString());
			response.headers()
				.firstValue("Set-Cookie")
				.ifPresent(cookie -> sessionId = cookie.substring(cookie.indexOf('=') + 1, cookie.indexOf(';')));
			return response;
		}

	}

}
