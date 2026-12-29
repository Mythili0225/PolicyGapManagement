package com.policygapmanagement.schema;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

import com.policygapmanagement.Browser;
import com.policygapmanagement.common.ReviewStatus;
import com.policygapmanagement.sampledata.SampleDataRegistration;
import com.policygapmanagement.schema.SchemaFixture.Run;
import com.policygapmanagement.schema.SchemaFixture.Seed;

import static com.policygapmanagement.Browser.assertError;
import static com.policygapmanagement.Browser.json;
import static org.assertj.core.api.Assertions.assertThat;

/** Reads the review list (A04) over HTTP from a temporary database. */
class ReviewListIT extends ReviewApiTestSupport {

	private static final String REVIEWS = "/api/v1/reviews";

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
		Browser browser = anonymous();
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
