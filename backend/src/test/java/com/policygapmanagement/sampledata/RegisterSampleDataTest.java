package com.policygapmanagement.sampledata;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

class RegisterSampleDataTest {

	@Test
	void acceptsALocalDatabase() {
		String url = "jdbc:postgresql://127.0.0.1:5433/policygapmanagement_db";
		assertThat(RegisterSampleData.requireLocal(url)).isEqualTo(url);
	}

	@ParameterizedTest
	@ValueSource(strings = { "jdbc:postgresql://db.example.com:5432/policygapmanagement_db",
			"jdbc:postgresql://localhost.example.com/db", "jdbc:postgresql://127.0.0.1,db.example.com/db",
			"jdbc:postgresql://127.0.0.1/db?PGHOST=db.example.com" })
	void refusesAnyOtherDatabase(String url) {
		assertThatIllegalStateException().isThrownBy(() -> RegisterSampleData.requireLocal(url));
	}

}
