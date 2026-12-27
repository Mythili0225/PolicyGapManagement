package com.policygapmanagement.schema;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.policygapmanagement.TemporaryDatabase;
import com.policygapmanagement.schema.SchemaFixture.Run;
import com.policygapmanagement.schema.SchemaFixture.Seed;

import static com.policygapmanagement.schema.SchemaTestSupport.CHECK;
import static com.policygapmanagement.schema.SchemaTestSupport.PERMISSION;
import static com.policygapmanagement.schema.SchemaTestSupport.rejected;
import static org.assertj.core.api.Assertions.assertThat;

/** Upgrades a temporary V6 database that already holds reviews to V7. */
class NameMigrationIT {

	private static final List<String> NEW_COLUMNS = List.of("assignment.employee_name_ja", "assignment.project_name",
			"assignment.project_name_ja", "officer.officer_name", "officer.officer_name_ja");

	private static final String NEW_KEYS = "'{officer_name,officer_name_ja,employee_name_ja,project_name,project_name_ja}'";

	private static TemporaryDatabase database;

	private static JdbcTemplate owner;

	private static JdbcTemplate app;

	private static Map<String, List<String>> rowsBefore;

	private static List<String> rightsBefore;

	private static List<String> rulesBefore;

	private static List<String> historyBefore;

	@BeforeAll
	static void upgradeADatabaseInUse() throws Exception {
		database = new TemporaryDatabase();
		owner = new JdbcTemplate(database.owner());
		app = new JdbcTemplate(database.app());
		database.migrate("6");
		TransactionTemplate transaction = new TransactionTemplate(new JdbcTransactionManager(owner.getDataSource()));
		transaction.executeWithoutResult(status -> {
			Seed approved = SchemaFixture.seed(owner, "approved");
			SchemaFixture.confirm(owner, approved);
			Run run = SchemaFixture.run(owner, approved);
			long latest = SchemaFixture.acceptAndRecheck(owner, approved, run, 2, SchemaFixture.COMPLIANT);
			SchemaFixture.approve(owner, approved, latest);
			owner.update("""
					insert into audit_event (review_id, actor_type, action, occurred_at, outcome)
					values (?, 'SYSTEM', 'RUN_SAVED', now(), 'SUCCESS')""", approved.review());
			SchemaFixture.seed(owner, "new");
		});
		rowsBefore = rows();
		rightsBefore = rights();
		rulesBefore = rules();
		historyBefore = history();

		database.migrate("7");
	}

	@AfterAll
	static void removeDatabase() {
		if (database != null) {
			database.close();
		}
	}

	@Test
	void existingRowsAreUnchanged() {
		assertThat(rowsBefore).hasSize(15).allSatisfy((table, rows) -> assertThat(rows).as(table).isNotEmpty());
		assertThat(rows()).isEqualTo(rowsBefore);
		assertThat(owner.queryForObject("select count(*) from officer where num_nonnulls(officer_name, officer_name_ja) > 0",
				Integer.class))
			.isZero();
		assertThat(owner.queryForObject("""
				select count(*) from assignment
				where num_nonnulls(employee_name_ja, project_name, project_name_ja) > 0""", Integer.class))
			.isZero();
	}

	@Test
	void earlierMigrationsAreUntouched() {
		assertThat(historyBefore).hasSize(6);
		assertThat(history()).hasSize(7).startsWith(historyBefore.toArray(String[]::new));
	}

	@Test
	void constraintsAndTriggersAreKept() {
		assertThat(rules()).containsAll(rulesBefore).hasSize(rulesBefore.size() + 5);
	}

	@Test
	void runtimeAccountCanOnlyReadTheNewColumns() {
		assertThat(rights().stream().filter(right -> !NEW_COLUMNS.contains(right.split(" ")[0])))
			.containsExactlyElementsOf(rightsBefore);
		assertThat(rights().stream().filter(right -> NEW_COLUMNS.contains(right.split(" ")[0])))
			.containsExactlyInAnyOrderElementsOf(NEW_COLUMNS.stream().map(column -> column + " SELECT").toList());
		rejected(app, PERMISSION, "update officer set officer_name = 'x'");
		rejected(app, PERMISSION, "update assignment set project_name_ja = 'x'");
	}

	@Test
	void namesAreStoredExactlyAndCannotBeBlank() {
		for (String column : NEW_COLUMNS) {
			String table = column.split("\\.")[0];
			String name = column.split("\\.")[1];
			// Rolled back, so the other tests still see the upgraded rows.
			new TransactionTemplate(new JdbcTransactionManager(owner.getDataSource())).executeWithoutResult(status -> {
				status.setRollbackOnly();
				String longest = "漢".repeat(120);
				owner.update("update " + table + " set " + name + " = ?", longest);
				assertThat(owner.queryForList("select distinct " + name + " from " + table, String.class))
					.containsExactly(longest);
			});
			rejected(owner, CHECK, "update " + table + " set " + name + " = '  '");
		}
	}

	/** All rows without the new columns. */
	private static Map<String, List<String>> rows() {
		Map<String, List<String>> rows = new LinkedHashMap<>();
		owner.queryForList("select tablename from pg_tables where schemaname = 'public' and tablename <> "
				+ "'flyway_schema_history' order by 1", String.class)
			.forEach(table -> rows.put(table, owner.queryForList(
					"select (to_jsonb(t) - " + NEW_KEYS + "::text[])::text from " + table + " t order by 1",
					String.class)));
		return rows;
	}

	private static List<String> rights() {
		return owner.queryForList("""
				select c.relname || '.' || a.attname || ' ' || p.name
				from pg_class c join pg_attribute a on a.attrelid = c.oid and a.attnum > 0 and not a.attisdropped
				cross join unnest(array['SELECT', 'INSERT', 'UPDATE', 'REFERENCES']) as p(name)
				where c.relnamespace = 'public'::regnamespace and c.relkind = 'r'
				  and has_column_privilege('policygap_app', c.oid, a.attnum, p.name)
				union all
				select c.relname || ' ' || p.name from pg_class c
				cross join unnest(array['SELECT', 'INSERT', 'DELETE', 'TRUNCATE', 'TRIGGER']) as p(name)
				where c.relnamespace = 'public'::regnamespace and c.relkind = 'r'
				  and has_table_privilege('policygap_app', c.oid, p.name)
				order by 1""", String.class);
	}

	private static List<String> rules() {
		return owner.queryForList("""
				select conrelid::regclass || ' ' || conname || ' ' || pg_get_constraintdef(oid) from pg_constraint
				where connamespace = 'public'::regnamespace
				union all
				select pg_get_triggerdef(oid) from pg_trigger where not tgisinternal
				union all
				select pg_get_functiondef(oid) from pg_proc where pronamespace = 'public'::regnamespace
				order by 1""", String.class);
	}

	private static List<String> history() {
		return owner.queryForList("select h::text from flyway_schema_history h order by installed_rank", String.class);
	}

}
