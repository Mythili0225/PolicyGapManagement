package com.policygapmanagement.schema;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import com.policygapmanagement.schema.SchemaFixture.Seed;

import static com.policygapmanagement.schema.SchemaFixture.COMPLIANT;
import static com.policygapmanagement.schema.SchemaFixture.USB_GAP;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/** Two runtime connections with overlapping transactions. Each test waits until one really blocks the other. */
class ConcurrencyIT extends SchemaTestSupport {

	private static final String EDIT = "update rule set target_value = '10' where rule_id = ?";

	@Value("${spring.datasource.url}")
	private String url;

	@Value("${spring.datasource.username}")
	private String user;

	@Value("${spring.datasource.password}")
	private String password;

	private final ExecutorService executor = Executors.newSingleThreadExecutor();

	private Seed seed;

	private Session first;

	private Session second;

	@BeforeEach
	void open() throws SQLException {
		seed = ownerTransaction.execute(status -> SchemaFixture.seed(owner, "IT-" + UUID.randomUUID()));
		first = new Session();
		second = new Session();
	}

	@AfterEach
	void close() throws SQLException {
		first.connection.close();
		second.connection.close();
		executor.shutdownNow();
		ownerTransaction.executeWithoutResult(status -> SchemaFixture.delete(owner, seed));
	}

	@Test
	void confirmationWaitsForAnEditInProgress() throws Exception {
		first.jdbc.update(EDIT, lockRule());
		Future<?> confirmation = blocked(() -> {
			SchemaFixture.confirm(second.jdbc, seed);
			second.connection.commit();
			return null;
		});
		first.connection.commit();
		confirmation.get(10, TimeUnit.SECONDS);

		assertThat(target()).isEqualTo("10");
		rejectedBecause("A confirmed policy version cannot change", app,
				"update rule set target_value = '3' where rule_id = ?", lockRule());
	}

	@Test
	void editIsRejectedAfterWaitingForAConfirmation() throws Exception {
		SchemaFixture.confirm(first.jdbc, seed);
		Future<?> edit = blocked(() -> second.jdbc.update(EDIT, lockRule()));
		first.connection.commit();

		assertRejected(edit, "A confirmed policy version cannot change");
		assertThat(target()).isEqualTo("5");
	}

	@Test
	void editIsRejectedWhenAnotherReviewConfirmsTheSharedPolicy() throws Exception {
		Seed other = ownerTransaction.execute(status -> SchemaFixture.sharePolicy(owner, seed));
		SchemaFixture.confirm(first.jdbc, other);
		Future<?> edit = blocked(() -> second.jdbc.update(EDIT, lockRule()));
		first.connection.commit();

		assertRejected(edit, "A confirmed policy version cannot change");
		assertThat(target()).isEqualTo("5");
	}

	@Test
	void editSucceedsWhenTheConfirmationIsRolledBack() throws Exception {
		SchemaFixture.confirm(first.jdbc, seed);
		Future<?> edit = blocked(() -> {
			second.jdbc.update(EDIT, lockRule());
			second.connection.commit();
			return null;
		});
		first.connection.rollback();
		edit.get(10, TimeUnit.SECONDS);
		assertThat(target()).isEqualTo("10");
	}

	@Test
	void newRunIsRejectedAfterWaitingForAnApproval() throws Exception {
		Map<String, Long> settings = passingRun();
		SchemaFixture.approve(first.jdbc, seed, latestRun());
		SchemaFixture.saveRun(second.jdbc, seed, settings, 2, null, USB_GAP);
		Future<?> commit = blocked(() -> {
			second.connection.commit();
			return null;
		});
		first.connection.commit();

		assertRejected(commit, "An approved review cannot be assessed again");
		assertThat(count("assessment")).isEqualTo(1);
		assertThat(count("approval")).isEqualTo(1);
	}

	@Test
	void approvalIsRejectedAfterWaitingForANewRun() throws Exception {
		Map<String, Long> settings = passingRun();
		long passing = latestRun();
		SchemaFixture.saveRun(first.jdbc, seed, settings, 2, null, USB_GAP);
		// Runs the commit-time check now, which holds the transaction at that point.
		first.jdbc.execute("set constraints all immediate");
		Future<?> approval = blocked(() -> {
			SchemaFixture.approve(second.jdbc, seed, passing);
			return null;
		});
		first.connection.commit();

		assertRejected(approval, "A newer assessment exists");
		assertThat(count("approval")).isZero();
	}

	private Map<String, Long> passingRun() {
		SchemaFixture.confirm(app, seed);
		return appTransaction.execute(status -> {
			Map<String, Long> settings = SchemaFixture.settings(app, seed, COMPLIANT);
			SchemaFixture.saveRun(app, seed, settings, 1, null, COMPLIANT);
			return settings;
		});
	}

	/** Starts work on the second connection and returns once PostgreSQL reports it waiting for the first. */
	private Future<?> blocked(Callable<?> work) throws InterruptedException {
		Future<?> result = executor.submit(work);
		long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
		while (!app.queryForObject("select ? = any(pg_blocking_pids(?))", Boolean.class, first.pid, second.pid)) {
			assertThat(result.isDone()).as("finished without waiting").isFalse();
			assertThat(System.nanoTime()).as("waiting for the lock").isLessThan(deadline);
			Thread.sleep(20);
		}
		return result;
	}

	private void assertRejected(Future<?> result, String reason) {
		assertRejection(catchThrowable(() -> result.get(10, TimeUnit.SECONDS)), reason);
	}

	private long lockRule() {
		return seed.rules().get("LOCK");
	}

	private String target() {
		return app.queryForObject("select target_value from rule where rule_id = ?", String.class, lockRule());
	}

	private long latestRun() {
		return app.queryForObject("select max(run_id) from assessment where review_id = ?", Long.class,
				seed.review());
	}

	private int count(String table) {
		return app.queryForObject("select count(*) from " + table + " where review_id = ?", Integer.class,
				seed.review());
	}

	private final class Session {

		private final Connection connection;

		private final JdbcTemplate jdbc;

		private final int pid;

		Session() throws SQLException {
			connection = DriverManager.getConnection(url, user, password);
			connection.setAutoCommit(false);
			jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
			pid = jdbc.queryForObject("select pg_backend_pid()", Integer.class);
			connection.commit();
		}

	}

}
