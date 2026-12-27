package com.policygapmanagement;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/** An empty PostgreSQL container with the two restricted accounts. Separate from the local database. */
public final class TemporaryDatabase implements AutoCloseable {

	public final String appPassword = UUID.randomUUID().toString();

	public final String migrationPassword = UUID.randomUUID().toString();

	private final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17")
		.withDatabaseName("policygapmanagement_db")
		.withUsername("policygap_user");

	public TemporaryDatabase() throws IOException, InterruptedException {
		postgres.start();
		postgres.copyFileToContainer(MountableFile.forHostPath("scripts/local-roles.sql"), "/tmp/local-roles.sql");
		ExecResult roles = postgres.execInContainer("psql", "-U", "policygap_user", "-d", "policygapmanagement_db", "-v",
				"app_password=" + appPassword, "-v", "migration_password=" + migrationPassword, "-f",
				"/tmp/local-roles.sql");
		if (roles.getExitCode() != 0) {
			throw new IllegalStateException(roles.getStderr());
		}
	}

	public String url() {
		return postgres.getJdbcUrl();
	}

	/** Connects as policygap_app. */
	public DriverManagerDataSource app() {
		return new DriverManagerDataSource(url(), "policygap_app", appPassword);
	}

	/** Connects as policygap_migrator. */
	public DriverManagerDataSource owner() {
		return new DriverManagerDataSource(url(), "policygap_migrator", migrationPassword);
	}

	/** Applies the migrations up to a version, or all of them for "latest". */
	public void migrate(String target) {
		Flyway.configure()
			.dataSource(owner())
			.locations("classpath:db/migration")
			.placeholders(Map.of("runtime_account", "policygap_app"))
			.target(target)
			.load()
			.migrate();
	}

	@Override
	public void close() {
		postgres.stop();
	}

}
