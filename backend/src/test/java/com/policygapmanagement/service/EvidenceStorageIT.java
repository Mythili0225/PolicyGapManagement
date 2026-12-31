package com.policygapmanagement.service;

import org.junit.jupiter.api.Test;

import com.policygapmanagement.TemporaryStorage;
import com.policygapmanagement.exception.StorageUnavailableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** Stores files in a temporary Azurite container. */
class EvidenceStorageIT {

	@Test
	void keepsFilesPrivateAndNeverReplacesThem() {
		TemporaryStorage azurite = new TemporaryStorage();
		EvidenceStorage storage = new EvidenceStorage(azurite.connectionString, "evidence");
		assertThat(storage.read("a/b.pdf")).isEmpty();
		storage.store("a/b.pdf", new byte[] { 1 });
		assertThat(storage.read("a/b.pdf")).hasValue(new byte[] { 1 });
		assertThat(storage.read("a/c.pdf")).isEmpty();
		assertThat(azurite.publicAccess()).isNull();
		assertThatExceptionOfType(StorageUnavailableException.class)
			.isThrownBy(() -> storage.store("a/b.pdf", new byte[] { 2 }));
		assertThat(azurite.files()).containsOnlyKeys("a/b.pdf");
		assertThat(azurite.files().get("a/b.pdf")).containsExactly(1);
		storage.delete("a/b.pdf");
		storage.delete("a/b.pdf");
		assertThat(azurite.files()).isEmpty();
	}

}
