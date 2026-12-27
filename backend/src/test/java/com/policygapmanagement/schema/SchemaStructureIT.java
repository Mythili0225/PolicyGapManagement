package com.policygapmanagement.schema;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

/** Compares the migrated schema with the Detailed Design. */
class SchemaStructureIT extends SchemaTestSupport {

	private static final String BUSINESS_TABLES = """
			c.relnamespace = 'public'::regnamespace and c.relkind = 'r' and c.relname <> 'flyway_schema_history'""";

	/** design-columns.csv holds the 93 columns of sheet 09_Columns and the 5 name columns approved for V7. */
	@Test
	void columnsMatchTheDesign() throws IOException {
		List<String> designed = new ClassPathResource("design-columns.csv").getContentAsString(StandardCharsets.UTF_8)
			.lines()
			.toList();
		List<String> actual = owner.queryForList("""
				select concat_ws(',', c.relname, a.attname, format_type(a.atttypid, a.atttypmod),
				    case when a.attnotnull then 'required' else 'nullable' end)
				from pg_class c join pg_attribute a on a.attrelid = c.oid and a.attnum > 0 and not a.attisdropped
				where """ + " " + BUSINESS_TABLES, String.class);
		assertThat(designed).hasSize(98);
		assertThat(actual).containsExactlyInAnyOrderElementsOf(designed);
		assertThat(actual.stream().map(line -> line.split(",")[0]).distinct()).hasSize(15);
	}

	@Test
	void everyTableAndColumnHasAComment() {
		assertThat(owner.queryForList("""
				select c.relname || '.' || coalesce(a.attname, '')
				from pg_class c join pg_attribute a on a.attrelid = c.oid and a.attnum > 0 and not a.attisdropped
				where (col_description(c.oid, a.attnum) is null or obj_description(c.oid, 'pg_class') is null) and """
				+ " " + BUSINESS_TABLES, String.class))
			.isEmpty();
	}

	@Test
	void keysMatchTheDesign() {
		assertThat(constraints('p')).hasSize(15);
		assertThat(constraints('f')).hasSize(23).noneMatch(definition -> definition.contains("CASCADE"));
		assertThat(owner.queryForObject("""
				select count(*) from information_schema.columns
				where table_schema = 'public' and identity_generation = 'ALWAYS'""", Integer.class)).isEqualTo(13);
		assertThat(constraints('u')).containsExactlyInAnyOrder("officer UNIQUE (login_name)",
				"assignment UNIQUE (employee_ref, project_ref, client_ref, device_ref, start_date)",
				"policy UNIQUE (client_ref, project_ref, version)", "rule UNIQUE (policy_id, control_code)",
				"review UNIQUE (assignment_id, policy_id)", "setting UNIQUE (review_id, rule_id)",
				"assessment UNIQUE (review_id, run_no)", "assessment UNIQUE (review_id, run_id)",
				"finding UNIQUE (run_id, setting_id)", "correction UNIQUE (run_id)",
				"correction_item UNIQUE (correction_id, finding_id)", "response UNIQUE (correction_id, version)",
				"evidence UNIQUE (response_id, item_id)", "evidence UNIQUE (blob_key)", "approval UNIQUE (run_id)");
	}

	@Test
	void everyForeignKeyIsIndexed() {
		assertThat(owner.queryForList("""
				select k.conname from pg_constraint k
				where k.contype = 'f' and k.connamespace = 'public'::regnamespace and not exists (
				    select 1 from pg_index i where i.indrelid = k.conrelid and i.indkey[0] = k.conkey[1])""",
				String.class))
			.isEmpty();
		assertThat(owner.queryForList("select indexdef from pg_indexes where schemaname = 'public'", String.class))
			.anyMatch(index -> index.endsWith("(officer_id, status)"))
			.anyMatch(index -> index.endsWith("(review_id, occurred_at DESC, event_id DESC)"));
	}

	private List<String> constraints(char type) {
		return owner.queryForList("""
				select conrelid::regclass || ' ' || pg_get_constraintdef(oid) from pg_constraint
				where contype = ?::"char" and connamespace = 'public'::regnamespace
				  and conrelid <> 'flyway_schema_history'::regclass""", String.class, String.valueOf(type));
	}

}
