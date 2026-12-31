package com.policygapmanagement.schema;

import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

import com.policygapmanagement.Browser;
import com.policygapmanagement.sampledata.SampleDataRegistration;

import static com.policygapmanagement.Browser.assertError;
import static org.assertj.core.api.Assertions.assertThat;

/** Reads the agreement PDFs of the sample reviews over HTTP from a temporary database. */
class AgreementIT extends ReviewApiTestSupport {

	@BeforeEach
	void registerSampleData() {
		new SampleDataRegistration(owner.getDataSource()).register(PASSWORD);
	}

	@ParameterizedTest
	@CsvSource({ "Client A,en,cnt-001-v1-en", "Client A,ja,cnt-001-v1-ja", "Client B,en,cnt-002-v1-en",
			"Client B,ja,cnt-002-v1-ja" })
	void returnsTheAgreementOfTheReview(String client, String language, String file) throws Exception {
		Map<String, Object> before = contents();
		long id = id(client);
		HttpResponse<byte[]> response = signedIn("officer_demo").send("GET", path(id, language), null,
				BodyHandlers.ofByteArray());
		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.headers().firstValue("Content-Type")).hasValue("application/pdf");
		assertThat(response.headers().firstValue("Cache-Control").orElseThrow()).contains("no-store", "private");
		assertThat(response.headers().firstValue("Content-Disposition"))
			.hasValue("inline; filename=\"agreement-" + id + "-" + language + ".pdf\"");
		assertThat(response.headers().map().toString()).doesNotContain("cnt-00");
		assertThat(response.body())
			.isEqualTo(new ClassPathResource("agreements/" + file + ".pdf").getContentAsByteArray());
		assertThat(contents()).isEqualTo(before);
	}

	@Test
	void staysTheSameWhenADraftRuleChanges() throws Exception {
		Browser browser = signedIn("officer_demo");
		String path = path(id("Client B"), "en");
		byte[] before = browser.send("GET", path, null, BodyHandlers.ofByteArray()).body();
		assertThat(owner.update("""
				update rule set target_value = '10' where control_code = 'LOCK'
				and policy_id = (select policy_id from policy where client_ref = 'Client B')""")).isEqualTo(1);
		assertThat(browser.send("GET", path, null, BodyHandlers.ofByteArray()).body()).isEqualTo(before);
	}

	@Test
	void refusesAnonymousAndDeactivatedOfficers() throws Exception {
		String path = path(id("Client B"), "en");
		assertError(anonymous().send("GET", path, null), 401, "AUTH", "M01");
		Browser browser = signedIn("officer_demo");
		owner.update("update officer set active = false where login_name = 'officer_demo'");
		assertError(browser.send("GET", path, null), 401, "AUTH", "M01");
	}

	@Test
	void hidesTheAgreementOfAnotherOfficer() throws Exception {
		Browser browser = signedIn("test_officer");
		assertError(browser.send("GET", path(id("Client B"), "en"), null), 404, "MISSING", "M03");
		assertError(browser.send("GET", path(999999, "en"), null), 404, "MISSING", "M03");
	}

	/** The request can only choose the language. */
	@ParameterizedTest
	@ValueSource(strings = { "", "?lang=", "?lang=EN", "?lang=fr", "?lang=en-001",
			"?lang=en%2F..%2F..%2Fapplication.yml", "?lang=../cnt-001-v1-en", "?file=cnt-001-v1-en.pdf" })
	void acceptsNoOtherSelection(String query) throws Exception {
		Browser browser = signedIn("officer_demo");
		assertError(browser.send("GET", "/api/v1/reviews/" + id("Client B") + "/agreement" + query, null), 422,
				"REQUEST", "M06");
	}

	@Test
	void ignoresAttemptsToNameAnotherAgreement() throws Exception {
		byte[] body = signedIn("officer_demo").send("GET",
				path(id("Client B"), "en") + "&clientRef=Client+A&version=CNT-001+v1&file=cnt-001-v1", null,
				BodyHandlers.ofByteArray())
			.body();
		assertThat(body).isEqualTo(new ClassPathResource("agreements/cnt-002-v1-en.pdf").getContentAsByteArray());
	}

	@ParameterizedTest
	@ValueSource(strings = { "update assignment set client_ref = 'Client A' where client_ref = 'Client B'",
			"update assignment set project_ref = 'PRJ-001' where client_ref = 'Client B'",
			"update policy set version = 'CNT-002 v2' where client_ref = 'Client B'",
			"update policy set version = '../agreements/cnt-001-v1' where client_ref = 'Client B'" })
	void findsNoDocumentForAnotherClientProjectOrVersion(String change) throws Exception {
		long id = id("Client B");
		assertThat(owner.update(change)).isEqualTo(1);
		assertError(signedIn("officer_demo").send("GET", path(id, "en"), null), 404, "MISSING", "M03");
	}

	private long id(String client) {
		return owner.queryForObject("""
				select review_id from review join assignment using (assignment_id) where client_ref = ?""", Long.class,
				client);
	}

	private static String path(long id, String language) {
		return "/api/v1/reviews/" + id + "/agreement?lang=" + language;
	}

}
