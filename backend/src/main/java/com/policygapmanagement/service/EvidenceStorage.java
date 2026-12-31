package com.policygapmanagement.service;

import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;

import com.azure.core.util.BinaryData;
import com.azure.core.util.Context;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.BlobServiceVersion;
import com.azure.storage.blob.models.BlobHttpHeaders;
import com.azure.storage.blob.models.BlobRequestConditions;
import com.azure.storage.blob.models.BlobStorageException;
import com.azure.storage.blob.options.BlobParallelUploadOptions;
import com.azure.storage.common.policy.RequestRetryOptions;
import com.azure.storage.common.policy.RetryPolicyType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import com.policygapmanagement.exception.StorageUnavailableException;

/**
 * Private files of the test reports, in Azure Blob Storage or its local emulator Azurite. Only the server reads
 * them. Neither an address nor a key ever goes to the browser or into the database.
 */
@Component
public class EvidenceStorage {

	/** Two short attempts, so the officer gets an answer before the browser gives up. */
	private static final RequestRetryOptions RETRY = new RequestRetryOptions(RetryPolicyType.FIXED, 2,
			Duration.ofSeconds(3), Duration.ofMillis(200), Duration.ofMillis(200), null);

	/** Null if no storage is configured. */
	private final BlobContainerClient container;

	/** Does not connect yet, so the application also starts while the storage is down. */
	public EvidenceStorage(@Value("${policygap.evidence.connection-string}") String connectionString,
			@Value("${policygap.evidence.container}") String container) {
		this.container = StringUtils.hasText(connectionString) ? new BlobServiceClientBuilder()
			.connectionString(connectionString)
			// Azurite refuses versions that are newer than itself.
			.serviceVersion(BlobServiceVersion.V2025_01_05)
			.retryOptions(RETRY)
			.buildClient()
			.getBlobContainerClient(container) : null;
	}

	/** Never replaces an existing file. The container is created without public access. */
	public void store(String key, byte[] pdf) {
		run("store", () -> {
			container.createIfNotExists();
			container.getBlobClient(key)
				.uploadWithResponse(new BlobParallelUploadOptions(BinaryData.fromBytes(pdf))
					.setHeaders(new BlobHttpHeaders().setContentType("application/pdf"))
					.setRequestConditions(new BlobRequestConditions().setIfNoneMatch("*")), null, Context.NONE);
			return null;
		});
	}

	/** Empty if there is no such file. An outage is an error instead. */
	public Optional<byte[]> read(String key) {
		return run("read", () -> {
			try {
				return Optional.of(container.getBlobClient(key).downloadContent().toBytes());
			}
			catch (BlobStorageException ex) {
				if (ex.getStatusCode() == HttpStatus.NOT_FOUND.value()) {
					return Optional.empty();
				}
				throw ex;
			}
		});
	}

	/** Succeeds if there is no such file. */
	public void delete(String key) {
		run("delete", () -> container.getBlobClient(key).deleteIfExists());
	}

	private <T> T run(String action, Supplier<T> request) {
		if (container == null) {
			throw new StorageUnavailableException("No evidence storage is configured", null);
		}
		try {
			return request.get();
		}
		catch (RuntimeException ex) {
			throw new StorageUnavailableException("Could not " + action + " an evidence file", ex);
		}
	}

}
