package com.policygapmanagement.schema;

import java.util.List;
import java.util.Map;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import com.policygapmanagement.PolicyGapManagementApplication;

import static org.assertj.core.api.Assertions.assertThat;

class MigrationIT extends SchemaTestSupport {

	@Autowired
	private Flyway flyway;

	@Test
	void allMigrationsSucceeded() {
		assertThat(flyway.info().pending()).isEmpty();
		assertThat(history()).extracting(row -> row.get("version")).startsWith("1", "2", "3", "4", "5", "6", "7");
		assertThat(history()).extracting(row -> row.get("success")).containsOnly(true);
		assertThat(history()).extracting(row -> row.get("installed_by")).containsOnly("policygap_migrator");
		flyway.validate();
	}

	@Test
	void restartingDoesNotReapplyMigrations() {
		List<Map<String, Object>> before = history();
		try (ConfigurableApplicationContext restarted = new SpringApplicationBuilder(
				PolicyGapManagementApplication.class)
			.profiles("local")
			.run("--server.port=0")) {
			assertThat(restarted.getBean(Flyway.class).info().pending()).isEmpty();
		}
		assertThat(history()).isEqualTo(before);
	}

	private List<Map<String, Object>> history() {
		return owner.queryForList("select * from flyway_schema_history order by installed_rank");
	}

}
