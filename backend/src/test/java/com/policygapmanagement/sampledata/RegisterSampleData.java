package com.policygapmanagement.sampledata;

import java.util.Map;
import java.util.function.BiConsumer;

import javax.sql.DataSource;

import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Registers the sample data in the local database. Run it through {@code scripts/Register-SampleData.ps1}.
 *
 * <p>
 * It is part of the test sources so that it is never packaged with the application, and it is not a Spring
 * component, so the application cannot start it.
 */
public final class RegisterSampleData {

	private RegisterSampleData() {
	}

	public static void main(String[] args) {
		runLocally(args, "Sample data was not registered.", (database, settings) -> {
			Map<String, Integer> added = new SampleDataRegistration(database)
				.register(settings.getProperty("DEMO_OFFICER_PASSWORD"));
			if (added.isEmpty()) {
				System.out.println("The sample data is already registered. Nothing was changed.");
			}
			else {
				System.out.println("Registered sample data. Rows added:");
				added.forEach((table, rows) -> System.out.printf("  %-12s %d%n", table, rows));
			}
		});
	}

	/** Runs a command on the local database with the account that owns the tables. */
	static void runLocally(String[] args, String failure, BiConsumer<DataSource, Environment> command) {
		// Only reads the configuration. It starts neither the application nor Flyway.
		try (ConfigurableApplicationContext context = new SpringApplicationBuilder(Object.class)
			.web(WebApplicationType.NONE)
			.bannerMode(Banner.Mode.OFF)
			.logStartupInfo(false)
			.profiles("local")
			.run(args)) {
			Environment settings = context.getEnvironment();
			String url = requireLocal(settings.getRequiredProperty("spring.datasource.url"));
			command.accept(new DriverManagerDataSource(url, settings.getRequiredProperty("spring.flyway.user"),
					settings.getRequiredProperty("spring.flyway.password")), settings);
		}
		catch (IllegalStateException ex) {
			System.err.println(failure + " " + ex.getMessage());
			if (ex.getCause() != null) {
				System.err.println(ex.getCause().getMessage());
			}
			System.exit(1);
		}
	}

	/** Accepts only a plain address on this computer, without parameters that could redirect it. */
	static String requireLocal(String url) {
		if (!url.matches("jdbc:postgresql://(127\\.0\\.0\\.1|localhost|\\[::1])(:\\d+)?/\\w+")) {
			throw new IllegalStateException("DB_URL must point to a database on this computer.");
		}
		return url;
	}

}
