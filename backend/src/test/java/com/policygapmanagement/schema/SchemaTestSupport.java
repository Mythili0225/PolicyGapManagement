package com.policygapmanagement.schema;

import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/** Shared access to the local database through the runtime and migration accounts. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("local")
abstract class SchemaTestSupport {

	static final String FOREIGN_KEY = "23503";
	static final String UNIQUE = "23505";
	static final String CHECK = "23514";
	static final String NOT_NULL = "23502";
	static final String PERMISSION = "42501";

	/** Connects as policygap_app. */
	@Autowired
	JdbcTemplate app;

	/** Connects as policygap_migrator, which owns the tables. */
	JdbcTemplate owner;

	TransactionTemplate ownerTransaction;

	/** Commits as policygap_app. */
	TransactionTemplate appTransaction;

	@Autowired
	void connectAsOwner(@Value("${spring.datasource.url}") String url, @Value("${spring.flyway.user}") String user,
			@Value("${spring.flyway.password}") String password) {
		DriverManagerDataSource dataSource = new DriverManagerDataSource(url, user, password);
		owner = new JdbcTemplate(dataSource);
		ownerTransaction = new TransactionTemplate(new JdbcTransactionManager(dataSource));
		appTransaction = new TransactionTemplate(new JdbcTransactionManager(app.getDataSource()));
	}

	/** Runs work as the owner, applies the checks that normally wait for commit, and rolls everything back. */
	void rolledBack(Runnable work) {
		ownerTransaction.executeWithoutResult(status -> {
			status.setRollbackOnly();
			work.run();
			owner.execute("set constraints all immediate");
		});
	}

	/** Uses a savepoint, because PostgreSQL otherwise rejects every statement after a failed one. */
	void rejectedInTransaction(String sqlState, String sql, Object... args) {
		owner.execute("savepoint attempt");
		rejected(owner, sqlState, sql, args);
		owner.execute("rollback to savepoint attempt");
	}

	static void rejected(JdbcTemplate jdbc, String sqlState, String sql, Object... args) {
		DataAccessException error = catchThrowableOfType(DataAccessException.class, () -> jdbc.update(sql, args));
		assertThat(error).as(sql).isNotNull();
		assertThat(((SQLException) error.getMostSpecificCause()).getSQLState()).as(sql).isEqualTo(sqlState);
	}

	/** Expects one of the triggers to reject the statement for the given reason. */
	static void rejectedBecause(String reason, JdbcTemplate jdbc, String sql, Object... args) {
		assertRejection(catchThrowable(() -> jdbc.update(sql, args)), reason);
	}

	/** Runs work as the runtime account and expects every statement to succeed but the commit to fail. */
	void commitRejectedBecause(String reason, Runnable work) {
		AtomicBoolean reachedCommit = new AtomicBoolean();
		Throwable error = catchThrowable(() -> appTransaction.executeWithoutResult(status -> {
			work.run();
			reachedCommit.set(true);
		}));
		assertRejection(error, reason);
		assertThat(reachedCommit).as("rejected at commit").isTrue();
	}

	static void assertRejection(Throwable error, String reason) {
		assertThat(error).as(reason).isNotNull();
		SQLException cause = (SQLException) NestedExceptionUtils.getMostSpecificCause(error);
		assertThat(cause.getMessage()).contains(reason);
		assertThat(cause.getSQLState()).isEqualTo(CHECK);
	}

}
