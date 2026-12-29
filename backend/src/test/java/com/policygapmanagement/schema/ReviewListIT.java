package com.policygapmanagement.schema;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Stream;

import jakarta.persistence.EntityManagerFactory;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

import com.policygapmanagement.Browser;
import com.policygapmanagement.TemporaryDatabase;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.sampledata.SampleDataRegistration;
import com.policygapmanagement.schema.SchemaFixture.Run;
import com.policygapmanagement.schema.SchemaFixture.Seed;

import static com.policygapmanagement.Browser.assertError;
import static com.policygapmanagement.Browser.json;
import static org.assertj.core.api.Assertions.assertThat;

/** Reads the review list (A04) over HTTP from a temporary database. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@DirtiesContext
class ReviewListIT {

	private static final String REVIEWS = "/api/v1/reviews";

	private static final String PASSWORD = UUID.randomUUID().toString();

	private static final List<String> TABLES = List.of("officer", "assignment", "policy", "rule", "review", "setting",
			"assessment", "finding", "correction", "correction_item", "response", "evidence", "evidence_review",
			"approval", "audit_event");

	private static TemporaryDatabase database;

	@Autowired
	private ServletWebServerApplicationContext server;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	private JdbcTemplate owner;

	private TransactionTemplate transaction;

	private long officer;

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
	void createOfficer() {
		owner = new JdbcTemplate(database.owner());
		transaction = new TransactionTemplate(new JdbcTransactionManager(owner.getDataSource()));
		owner.execute("truncate " + String.join(", ", TABLES));
		officer = SchemaFixture.insert(owner, """
				insert into officer (login_name, password_hash, role, active)
				values ('test_officer', ?, 'SECURITY_OFFICER', true) returning officer_id""",
				passwordEncoder.encode(PASSWORD));
	}

	// Sample data

	@Test
	void showsTheRegisteredSampleData() throws Exception {
		new SampleDataRegistration(owner.getDataSource()).register(PASSWORD);
		HttpResponse<String> response = signedIn("officer_demo").send("GET", REVIEWS, null);
		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode body = json(response);
		assertThat(body.propertyNames()).containsExactlyInAnyOrder("counts", "items");
		assertCounts(body, 2, 1, 1, 0);

		List<Long> ids = owner.queryForList("""
				select review_id from review join assignment using (assignment_id) order by client_ref""", Long.class);
		assertThat(body.get("items").get(0).toString()).isEqualTo("""
				{"reviewId":%d,"clientRef":"Client A","projectRef":"PRJ-001",\
				"projectName":{"en":"ERP Development","ja":"ERPシステム開発"},\
				"employeeRef":"EMP-002","employeeName":{"en":"Aoi Yamada","ja":"山田 葵"},"deviceRef":"PC-002",\
				"status":"APPROVED","passedCount":5,"requiredCount":5,"openGapCount":0,"revision":3}"""
			.formatted(ids.get(0)));
		assertThat(body.get("items").get(1).toString()).isEqualTo("""
				{"reviewId":%d,"clientRef":"Client B","projectRef":"PRJ-002",\
				"projectName":{"en":"Banking System","ja":"銀行システム開発"},\
				"employeeRef":"EMP-001","employeeName":{"en":"Arjun","ja":"アルジュン"},"deviceRef":"PC-001",\
				"status":"REVIEW_REQUIREMENTS","passedCount":null,"requiredCount":5,"openGapCount":0,"revision":0}"""
			.formatted(ids.get(1)));
		assertThat(response.body()).doesNotContain("officer", "assword", "bcrypt", "loginName");
	}

	// Access

	@Test
	void refusesAnonymousRequests() throws Exception {
		review("Client A", "PC-1");
		Browser browser = new Browser(server.getWebServer().getPort());
		assertError(browser.send("GET", REVIEWS, null), 401, "AUTH", "M01");
		assertError(browser.send("GET", REVIEWS + "?status=NONSENSE", null), 401, "AUTH", "M01");
	}

	@Test
	void endsTheSessionOfADeactivatedOfficer() throws Exception {
		review("Client A", "PC-1");
		Browser browser = signedIn("test_officer");
		owner.update("update officer set active = false");
		// Identity comes before input, so the invalid filter is not reported.
		assertError(browser.send("GET", REVIEWS + "?status=NONSENSE", null), 401, "AUTH", "M01");
		owner.update("update officer set active = true");
		assertError(browser.send("GET", REVIEWS, null), 401, "AUTH", "M01");
	}

	@Test
	void refusesASignedOutSession() throws Exception {
		Browser browser = signedIn("test_officer");
		assertThat(browser.send("GET", REVIEWS, null).statusCode()).isEqualTo(200);
		assertThat(browser.send("DELETE", Browser.SESSION, null).statusCode()).isEqualTo(204);
		assertError(browser.send("GET", REVIEWS, null), 401, "AUTH", "M01");
	}

	@Test
	void neverShowsReviewsOfAnotherOfficer() throws Exception {
		Seed own = review("Client A", "PC-1");
		Seed other = SchemaFixture.seed(owner, "Client B");
		firstRun(other, SchemaFixture.USB_GAP);
		Browser browser = signedIn("test_officer");

		JsonNode body = list(browser, "");
		assertThat(ids(body)).containsExactly(own.review());
		assertCounts(body, 1, 1, 0, 0);
		// Neither filters nor an invented parameter widen the scope.
		for (String query : List.of("?clientRef=Client+B", "?status=GAPS_FOUND",
				"?clientRef=Client+B&officerId=" + other.officer())) {
			JsonNode hidden = list(browser, query);
			assertThat(ids(hidden)).as(query).isEmpty();
			assertCounts(hidden, 0, 0, 0, 0);
		}
	}

	// Filters

	@Test
	void filtersTheListAndTheCountsAlike() throws Exception {
		Seed gaps = review("Client A", "PC-1");
		firstRun(gaps, SchemaFixture.USB_GAP);
		Seed approved = review("Client A", "PC-2");
		approve(approved);
		Seed unassessed = review("Client B", "PC-3");
		Browser browser = signedIn("test_officer");

		JsonNode all = list(browser, "");
		assertThat(ids(all)).containsExactly(gaps.review(), approved.review(), unassessed.review());
		assertCounts(all, 3, 2, 1, 1);

		JsonNode client = list(browser, "?clientRef=Client+A");
		assertThat(ids(client)).containsExactly(gaps.review(), approved.review());
		assertCounts(client, 2, 1, 1, 1);

		JsonNode status = list(browser, "?status=APPROVED");
		assertThat(ids(status)).containsExactly(approved.review());
		assertCounts(status, 1, 0, 1, 0);

		JsonNode both = list(browser, "?clientRef=Client+A&status=GAPS_FOUND");
		assertThat(ids(both)).containsExactly(gaps.review());
		assertCounts(both, 1, 1, 0, 1);

		assertThat(list(browser, "?clientRef=&status=")).isEqualTo(all);
	}

	@ParameterizedTest
	@ValueSource(strings = { "", "?clientRef=Client+B", "?clientRef=client+a", "?clientRef=Client", "?clientRef=%25",
			"?clientRef=x'+or+'1'%3D'1", "?status=APPROVED", "?clientRef=Client+A&status=IN_PROGRESS" })
	void answersWithAnEmptyListIfNothingMatches(String query) throws Exception {
		if (!query.isEmpty()) {
			review("Client A", "PC-1");
		}
		JsonNode body = list(signedIn("test_officer"), query);
		assertThat(body.toString()).isEqualTo("""
				{"counts":{"totalDevices":0,"pendingReviews":0,"approvedDevices":0,"openGaps":0},"items":[]}""");
	}

	@Test
	void rejectsInvalidFilters() throws Exception {
		Browser browser = signedIn("test_officer");
		for (String query : List.of("?status=UNKNOWN", "?status=approved", "?clientRef=%00",
				"?clientRef=" + "x".repeat(41))) {
			assertError(browser.send("GET", REVIEWS + query, null), 422, "REQUEST", "M06");
		}
	}

	@ParameterizedTest
	@EnumSource
	void supportsEveryStatus(ReviewStatus status) throws Exception {
		Seed review = review("顧客A", "PC-1");
		owner.update("update review set status = ?, confirmed_at = ?", status.name(),
				status == ReviewStatus.REVIEW_REQUIREMENTS ? null : new Timestamp(System.currentTimeMillis()));
		JsonNode body = list(signedIn("test_officer"),
				"?status=" + status + "&clientRef=" + URLEncoder.encode("顧客A", StandardCharsets.UTF_8));
		assertThat(ids(body)).containsExactly(review.review());
		assertThat(body.at("/items/0/status").asString()).isEqualTo(status.name());
		boolean approved = status == ReviewStatus.APPROVED;
		assertCounts(body, 1, approved ? 0 : 1, approved ? 1 : 0, 0);
	}

	// Assessments

	@Test
	void zeroPassesIsNotTheSameAsUnassessed() throws Exception {
		firstRun(review("Client A", "PC-1"),
				SchemaFixture.values("ALLOWED", "ALLOWED", "15", "DISABLED", "DISABLED"));
		// Saved as a draft without a run.
		Seed draft = review("Client B", "PC-2");
		SchemaFixture.confirm(owner, draft);
		SchemaFixture.settings(owner, draft, SchemaFixture.USB_GAP);

		JsonNode body = list(signedIn("test_officer"), "");
		assertThat(body.at("/items/0/passedCount").isInt()).isTrue();
		assertThat(body.at("/items/0/passedCount").asInt()).isZero();
		assertThat(body.at("/items/0/openGapCount").asInt()).isEqualTo(5);
		assertThat(body.at("/items/1").has("passedCount")).isTrue();
		assertThat(body.at("/items/1/passedCount").isNull()).isTrue();
		assertThat(body.at("/items/1/openGapCount").asInt()).isZero();
		assertCounts(body, 2, 2, 0, 5);
	}

	@Test
	void usesOnlyTheLatestOfSeveralRuns() throws Exception {
		Seed seed = review("Client A", "PC-TEST");
		Run first = transaction.execute(status -> {
			SchemaFixture.confirm(owner, seed);
			return SchemaFixture.run(owner, seed);
		});
		Browser browser = signedIn("test_officer");
		assertLatest(browser, 4, 1);

		// The second run repeats the gap. It must count once, not twice.
		Run second = transaction.execute(status -> SchemaFixture.correct(owner, seed, first.settings(),
				SchemaFixture.acceptAndRecheck(owner, seed, first, 2, SchemaFixture.USB_GAP)));
		assertLatest(browser, 4, 1);

		// The third run passes. The gaps found earlier are history now.
		transaction.executeWithoutResult(
				status -> SchemaFixture.acceptAndRecheck(owner, seed, second, 3, SchemaFixture.COMPLIANT));
		assertLatest(browser, 5, 0);
		assertThat(owner.queryForObject("select count(*) from finding where outcome = 'GAP'", Integer.class))
			.isEqualTo(2);
	}

	@Test
	void countsADeviceWithTwoReviewsOnce() throws Exception {
		approve(review("Client A", "PC-1"));
		review("Client B", "PC-1");
		JsonNode body = list(signedIn("test_officer"), "");
		assertThat(ids(body)).hasSize(2);
		assertCounts(body, 1, 1, 1, 0);
	}

	// Database access

	@Test
	void readsAnyNumberOfReviewsWithOneStatement() throws Exception {
		Browser browser = signedIn("test_officer");
		for (int i = 0; i < 8; i++) {
			firstRun(review("Client " + i, "PC-" + i), SchemaFixture.USB_GAP);
		}
		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.clear();
		assertThat(ids(list(browser, ""))).hasSize(8).doesNotHaveDuplicates();
		// One for the officer's account and one for the list.
		assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
	}

	@Test
	void changesNothing() throws Exception {
		approve(review("Client A", "PC-1"));
		firstRun(review("Client B", "PC-2"), SchemaFixture.USB_GAP);
		review("Client C", "PC-3");
		Browser browser = signedIn("test_officer");
		Map<String, Object> before = contents();
		for (String query : List.of("", "?clientRef=Client+A", "?status=GAPS_FOUND", "?status=invalid")) {
			browser.send("GET", REVIEWS + query, null);
		}
		assertThat(contents()).isEqualTo(before);
	}

	private void assertLatest(Browser browser, int passed, int gaps) throws Exception {
		JsonNode body = list(browser, "");
		assertThat(body.get("items")).hasSize(1);
		assertThat(body.at("/items/0/passedCount").asInt()).isEqualTo(passed);
		assertThat(body.at("/items/0/openGapCount").asInt()).isEqualTo(gaps);
		assertCounts(body, 1, 1, 0, gaps);
	}

	/** A review that belongs to the test officer. */
	private Seed review(String client, String device) {
		return transaction.execute(status -> {
			Seed seed = SchemaFixture.seed(owner, UUID.randomUUID().toString());
			owner.update("update review set officer_id = ? where review_id = ?", officer, seed.review());
			owner.update("delete from officer where officer_id = ?", seed.officer());
			owner.update("update assignment set client_ref = ?, device_ref = ? where assignment_id = ?", client, device,
					seed.assignment());
			// The version keeps policies apart, because one client can have several reviews.
			owner.update("update policy set client_ref = ?, version = ? where policy_id = ?", client,
					seed.policy(), seed.policy());
			return new Seed(client, officer, seed.assignment(), seed.policy(), seed.rules(), seed.review());
		});
	}

	private long firstRun(Seed seed, Map<String, String> values) {
		return transaction.execute(status -> {
			SchemaFixture.confirm(owner, seed);
			owner.update("update review set status = 'GAPS_FOUND' where review_id = ?", seed.review());
			return SchemaFixture.saveRun(owner, seed, SchemaFixture.settings(owner, seed, values), 1, null, values);
		});
	}

	private void approve(Seed seed) {
		long run = firstRun(seed, SchemaFixture.COMPLIANT);
		SchemaFixture.approve(owner, seed, run);
		owner.update("update review set status = 'APPROVED' where review_id = ?", seed.review());
	}

	/** Every row, including the ID of the transaction that wrote it. */
	private Map<String, Object> contents() {
		Map<String, Object> contents = new TreeMap<>();
		TABLES.forEach(table -> contents.put(table,
				owner.queryForList("select xmin::text, t::text from " + table + " t order by t::text")));
		return contents;
	}

	private Browser signedIn(String loginName) throws Exception {
		Browser browser = new Browser(server.getWebServer().getPort());
		browser.open();
		HttpResponse<String> response = browser.login(loginName, PASSWORD);
		assertThat(response.statusCode()).isEqualTo(200);
		browser.csrfToken = json(response).get("csrfToken").asString();
		return browser;
	}

	private static JsonNode list(Browser browser, String query) throws Exception {
		HttpResponse<String> response = browser.send("GET", REVIEWS + query, null);
		assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
		return json(response);
	}

	private static List<Long> ids(JsonNode body) {
		List<Long> ids = new ArrayList<>();
		body.get("items").forEach(item -> ids.add(item.get("reviewId").asLong()));
		return ids;
	}

	private static void assertCounts(JsonNode body, long devices, long pending, long approved, long gaps) {
		JsonNode counts = body.get("counts");
		assertThat(counts.propertyNames()).containsExactlyInAnyOrder("totalDevices", "pendingReviews",
				"approvedDevices", "openGaps");
		assertThat(Stream.of("totalDevices", "pendingReviews", "approvedDevices", "openGaps")
			.map(name -> counts.get(name).asLong())).containsExactly(devices, pending, approved, gaps);
	}

}
