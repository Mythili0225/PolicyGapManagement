package com.policygapmanagement.schema;

import java.io.IOException;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.persistence.Column;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.repository.Repository;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;
import com.policygapmanagement.common.ComparisonOperator;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.CorrectionStatus;
import com.policygapmanagement.common.FindingOutcome;
import com.policygapmanagement.common.OfficerRole;
import com.policygapmanagement.common.ResponseDecision;
import com.policygapmanagement.common.ReviewStatus;

import static org.assertj.core.api.Assertions.assertThat;

/** Compares the entities and repositories with the design and with the live database. */
class EntityMappingIT extends SchemaTestSupport {

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	@Autowired
	private ApplicationContext context;

	@Test
	void entitiesMapEveryDesignedColumn() throws IOException {
		List<String> designed = new ClassPathResource("design-columns.csv").getContentAsString(StandardCharsets.UTF_8)
			.lines()
			.toList();
		Set<String> mapped = columns().map(MappedColumn::describe).collect(Collectors.toCollection(TreeSet::new));
		assertThat(entities()).hasSize(15);
		assertThat(mapped).hasSize(93).containsExactlyInAnyOrderElementsOf(designed);
	}

	@Test
	void entitiesUpdateExactlyTheGrantedColumns() {
		List<String> granted = owner.queryForList("""
				select c.relname || '.' || a.attname from pg_class c
				join pg_attribute a on a.attrelid = c.oid and a.attnum > 0 and not a.attisdropped
				where c.relnamespace = 'public'::regnamespace and c.relkind = 'r'
				  and has_column_privilege('policygap_app', c.oid, a.attnum, 'UPDATE')""", String.class);
		assertThat(columns().filter(MappedColumn::updatable).map(column -> column.table() + "." + column.name()))
			.containsExactlyInAnyOrderElementsOf(granted);
	}

	@Test
	void entitiesWithoutUpdatableColumnsAreImmutable() {
		Set<String> updated = columns().filter(MappedColumn::updatable)
			.map(MappedColumn::table)
			.collect(Collectors.toSet());
		for (Class<?> entity : entities()) {
			assertThat(entity.isAnnotationPresent(Immutable.class)).as(entity.getSimpleName())
				.isEqualTo(!updated.contains(table(entity)));
		}
	}

	@Test
	void relationshipsAreLazyAndNeverCascade() {
		List<Annotation> relationships = entities().stream()
			.flatMap(entity -> Arrays.stream(entity.getDeclaredFields()))
			.flatMap(field -> Arrays.stream(field.getAnnotations()))
			.filter(annotation -> annotation.annotationType().getPackage().equals(Id.class.getPackage())
					&& annotation.annotationType().getSimpleName().matches("(One|Many)To(One|Many)"))
			.toList();
		// One per foreign key.
		assertThat(relationships).hasSize(23).allSatisfy(relationship -> {
			if (relationship instanceof ManyToOne many) {
				assertThat(many.fetch()).isEqualTo(FetchType.LAZY);
				assertThat(many.cascade()).isEmpty();
			}
			else {
				OneToOne one = (OneToOne) relationship;
				assertThat(one.fetch()).isEqualTo(FetchType.LAZY);
				assertThat(one.cascade()).isEmpty();
				assertThat(one.orphanRemoval()).isFalse();
			}
		});
	}

	static Stream<Arguments> enumConstraints() {
		return Stream.of(Arguments.of(OfficerRole.class, "ck_officer_role"),
				Arguments.of(ControlCode.class, "ck_rule_control_code"),
				Arguments.of(ReviewStatus.class, "ck_review_status"),
				Arguments.of(FindingOutcome.class, "ck_finding_outcome"),
				Arguments.of(CorrectionStatus.class, "ck_correction_status"),
				Arguments.of(ResponseDecision.class, "ck_response_decision"),
				Arguments.of(ActorType.class, "ck_audit_event_actor_type"));
	}

	@ParameterizedTest
	@MethodSource("enumConstraints")
	void enumsMatchTheDatabase(Class<? extends Enum<?>> type, String constraint) {
		assertThat(names(type)).containsExactlyInAnyOrderElementsOf(literals(constraint));
	}

	@Test
	void otherEnumsFitTheirColumns() {
		assertThat(literals("ck_rule_target")).containsAll(names(ComparisonOperator.class));
		assertThat(names(AuditAction.class)).allMatch(name -> name.length() <= 48);
		assertThat(names(AuditOutcome.class)).allMatch(name -> name.length() <= 24);
	}

	@Test
	void enumsAreStoredAsText() {
		assertThat(entities().stream()
			.flatMap(entity -> Arrays.stream(entity.getDeclaredFields()))
			.filter(field -> field.getType().isEnum())).hasSize(10)
			.allMatch(field -> field.getAnnotation(Enumerated.class).value() == EnumType.STRING);
	}

	@Test
	@SuppressWarnings("rawtypes")
	void repositoriesOfferNoDeletes() {
		Collection<Repository> repositories = context.getBeansOfType(Repository.class).values();
		assertThat(repositories).hasSize(15);
		Stream<Method> methods = repositories.stream()
			.flatMap(repository -> Arrays.stream(repository.getClass().getInterfaces()))
			.filter(type -> type.getPackageName().equals("com.policygapmanagement.repository"))
			.flatMap(type -> Arrays.stream(type.getMethods()));
		assertThat(methods.map(Method::getName)).isNotEmpty().allMatch(name -> name.matches("(find|save).*"));
	}

	@Test
	void hibernateOnlyValidatesTheSchema() {
		assertThat(entityManagerFactory.getProperties()).containsEntry("hibernate.hbm2ddl.auto", "validate");
	}

	@Test
	void connectionsUseReadCommitted() {
		assertThat(app.queryForObject("show transaction_isolation", String.class)).isEqualTo("read committed");
	}

	private record MappedColumn(String table, String name, String type, boolean nullable, boolean updatable) {

		String describe() {
			return String.join(",", table, name, type, nullable ? "nullable" : "required");
		}

	}

	private List<Class<?>> entities() {
		return entityManagerFactory.getMetamodel().getEntities().stream().<Class<?>>map(type -> type.getJavaType())
			.toList();
	}

	private static String table(Class<?> entity) {
		return entity.getAnnotation(Table.class).name();
	}

	/** A shared primary key is mapped twice, as an ID and as a relationship. It counts once. */
	private Stream<MappedColumn> columns() {
		return entities().stream()
			.flatMap(entity -> Arrays.stream(entity.getDeclaredFields()).map(field -> column(table(entity), field)))
			.distinct();
	}

	private static MappedColumn column(String table, Field field) {
		boolean id = field.isAnnotationPresent(Id.class);
		JoinColumn join = field.getAnnotation(JoinColumn.class);
		if (join != null) {
			return new MappedColumn(table, join.name(), "bigint", join.nullable(), join.updatable());
		}
		Column column = field.getAnnotation(Column.class);
		assertThat(column).as(table + "." + field.getName()).isNotNull();
		Class<?> type = field.getType();
		String sqlType = type == String.class || type.isEnum() ? "character varying(" + column.length() + ")"
				: Map.of("Long", "bigint", "long", "bigint", "int", "integer", "boolean", "boolean", "LocalDate", "date",
						"Instant", "timestamp(3) with time zone")
					.get(type.getSimpleName());
		return new MappedColumn(table, column.name(), sqlType, !id && column.nullable(), !id && column.updatable());
	}

	private static List<String> names(Class<? extends Enum<?>> type) {
		return Arrays.stream(type.getEnumConstants()).map(Enum::name).toList();
	}

	private List<String> literals(String constraint) {
		String definition = owner.queryForObject(
				"select pg_get_constraintdef(oid) from pg_constraint where conname = ?", String.class, constraint);
		return Pattern.compile("'([A-Z_]+)'").matcher(definition).results().map(match -> match.group(1)).toList();
	}

}
