package com.policygapmanagement.common;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LocalizedNameTest {

	@Test
	void keepsBothLanguages() {
		assertThat(LocalizedName.of("Misaki Sato", "佐藤 美咲", "officer_demo"))
			.isEqualTo(new LocalizedName("Misaki Sato", "佐藤 美咲"));
	}

	@Test
	void replacesAMissingTranslation() {
		assertThat(LocalizedName.of("Arjun", null, "EMP-001")).isEqualTo(new LocalizedName("Arjun", "Arjun"));
		assertThat(LocalizedName.of(" ", "アルジュン", "EMP-001")).isEqualTo(new LocalizedName("アルジュン", "アルジュン"));
	}

	@Test
	void usesTheReferenceWithoutAnyName() {
		assertThat(LocalizedName.of(null, "", "PRJ-001")).isEqualTo(new LocalizedName("PRJ-001", "PRJ-001"));
	}

}
