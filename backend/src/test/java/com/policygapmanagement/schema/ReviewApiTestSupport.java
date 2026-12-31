package com.policygapmanagement.schema;

import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.web.server.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

import com.policygapmanagement.Browser;
import com.policygapmanagement.TemporaryDatabase;
import com.policygapmanagement.TemporaryStorage;
import com.policygapmanagement.schema.SchemaFixture.Seed;

import static com.policygapmanagement.Browser.json;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Calls the review APIs over HTTP. The classes share one temporary database, which every test starts by emptying,
 * and one temporary evidence storage. Testcontainers removes both when the tests end.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = "spring.jpa.properties.hibernate.generate_statistics=true")
abstract class ReviewApiTestSupport {

	static final String PASSWORD = UUID.randomUUID().toString();

	private static final List<String> TABLES = List.of("officer", "assignment", "policy", "rule", "review", "setting",
			"assessment", "finding", "correction", "correction_item", "response", "evidence", "evidence_review",
			"approval", "audit_event");

	private static TemporaryDatabase database;

	private static TemporaryStorage storage;

	@Autowired
	private ServletWebServerApplicationContext server;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	EntityManagerFactory entityManagerFactory;

	JdbcTemplate owner;

	TransactionTemplate transaction;

	long officer;

	private static synchronized void createDatabase() throws Exception {
		if (database == null) {
			database = new TemporaryDatabase();
			storage = new TemporaryStorage();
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
		registry.add("EVIDENCE_STORAGE_CONNECTION_STRING", () -> storage.connectionString);
		registry.add("policygap.simulated-it.enabled", () -> true);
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

	/** A review that belongs to the test officer. */
	Seed review(String client, String device) {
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

	/** The new owner cannot sign in. */
	void transferToAnotherOfficer(Seed seed) {
		long other = SchemaFixture.insert(owner, """
				insert into officer (login_name, password_hash, role, active)
				values ('other_officer', 'unusable', 'SECURITY_OFFICER', true) returning officer_id""");
		owner.update("update review set officer_id = ? where review_id = ?", other, seed.review());
	}

	long firstRun(Seed seed, Map<String, String> values) {
		return transaction.execute(status -> {
			SchemaFixture.confirm(owner, seed);
			owner.update("update review set status = 'GAPS_FOUND' where review_id = ?", seed.review());
			return SchemaFixture.saveRun(owner, seed, SchemaFixture.settings(owner, seed, values), 1, null, values);
		});
	}

	void approve(Seed seed) {
		long run = firstRun(seed, SchemaFixture.COMPLIANT);
		SchemaFixture.approve(owner, seed, run);
		owner.update("update review set status = 'APPROVED' where review_id = ?", seed.review());
	}

	/** The report files, by their private names. */
	static Map<String, byte[]> files() {
		return storage.files();
	}

	/** Every row, including the ID of the transaction that wrote it. */
	Map<String, Object> contents() {
		Map<String, Object> contents = new TreeMap<>();
		TABLES.forEach(table -> contents.put(table,
				owner.queryForList("select xmin::text, t::text from " + table + " t order by t::text")));
		return contents;
	}

	/** Holds a lock until every call waits in the database, then releases it. */
	List<HttpResponse<String>> whileLocked(String lock, List<Callable<HttpResponse<String>>> calls)
			throws Exception {
		try (ExecutorService executor = Executors.newFixedThreadPool(calls.size());
				Connection connection = owner.getDataSource().getConnection();
				Statement statement = connection.createStatement()) {
			connection.setAutoCommit(false);
			statement.execute(lock);
			List<Future<HttpResponse<String>>> results = calls.stream().map(executor::submit).toList();
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
			while (owner.queryForObject("""
					select count(*) from pg_stat_activity
					where usename = 'policygap_app' and cardinality(pg_blocking_pids(pid)) > 0""",
					Integer.class) < calls.size()) {
				assertThat(System.nanoTime()).as("waiting for the lock").isLessThan(deadline);
				Thread.sleep(20);
			}
			connection.rollback();
			List<HttpResponse<String>> responses = new ArrayList<>();
			for (Future<HttpResponse<String>> result : results) {
				responses.add(result.get(20, TimeUnit.SECONDS));
			}
			return responses;
		}
	}

	Browser anonymous() {
		return new Browser(server.getWebServer().getPort());
	}

	Browser signedIn(String loginName) throws Exception {
		Browser browser = anonymous();
		browser.open();
		HttpResponse<String> response = browser.login(loginName, PASSWORD);
		assertThat(response.statusCode()).isEqualTo(200);
		browser.csrfToken = json(response).get("csrfToken").asString();
		return browser;
	}

}
