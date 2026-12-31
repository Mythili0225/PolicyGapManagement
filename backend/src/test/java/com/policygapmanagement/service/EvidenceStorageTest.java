package com.policygapmanagement.service;

import java.net.ServerSocket;

import org.junit.jupiter.api.Test;

import com.policygapmanagement.exception.StorageUnavailableException;

import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class EvidenceStorageTest {

	@Test
	void startsWithoutStorageButStoresNothing() {
		EvidenceStorage storage = new EvidenceStorage("", "evidence");
		assertUnavailable(storage);
	}

	@Test
	void reportsAnUnreachableStorage() throws Exception {
		int unused;
		try (ServerSocket socket = new ServerSocket(0)) {
			unused = socket.getLocalPort();
		}
		assertUnavailable(new EvidenceStorage("DefaultEndpointsProtocol=http;AccountName=test;AccountKey=dGVzdA==;"
				+ "BlobEndpoint=http://127.0.0.1:" + unused + "/test;", "evidence"));
	}

	private static void assertUnavailable(EvidenceStorage storage) {
		assertThatExceptionOfType(StorageUnavailableException.class)
			.isThrownBy(() -> storage.store("a.pdf", new byte[1]));
		assertThatExceptionOfType(StorageUnavailableException.class).isThrownBy(() -> storage.delete("a.pdf"));
		assertThatExceptionOfType(StorageUnavailableException.class).isThrownBy(() -> storage.read("a.pdf"));
	}

}
