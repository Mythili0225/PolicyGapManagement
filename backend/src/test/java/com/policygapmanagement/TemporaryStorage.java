package com.policygapmanagement;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.TreeMap;

import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.BlobServiceVersion;
import com.azure.storage.blob.models.PublicAccessType;
import org.testcontainers.containers.GenericContainer;

/** An empty Azurite container with its own account. Separate from the local evidence storage. */
public final class TemporaryStorage {

	private static final String IMAGE = "mcr.microsoft.com/azure-storage/azurite:3.38.0";

	public final String connectionString;

	private final BlobContainerClient container;

	/** Testcontainers stops it when the tests end. */
	@SuppressWarnings("resource")
	public TemporaryStorage() {
		byte[] random = new byte[64];
		new SecureRandom().nextBytes(random);
		String key = Base64.getEncoder().encodeToString(random);
		GenericContainer<?> azurite = new GenericContainer<>(IMAGE).withExposedPorts(10000)
			.withEnv("AZURITE_ACCOUNTS", "teststorage:" + key)
			.withCommand("azurite-blob", "--blobHost", "0.0.0.0", "--blobPort", "10000");
		azurite.start();
		this.connectionString = "DefaultEndpointsProtocol=http;AccountName=teststorage;AccountKey=" + key
				+ ";BlobEndpoint=http://127.0.0.1:" + azurite.getMappedPort(10000) + "/teststorage;";
		this.container = new BlobServiceClientBuilder().connectionString(connectionString)
			.serviceVersion(BlobServiceVersion.V2025_01_05)
			.buildClient()
			.getBlobContainerClient("evidence");
	}

	public Map<String, byte[]> files() {
		Map<String, byte[]> files = new TreeMap<>();
		if (container.exists()) {
			container.listBlobs()
				.forEach(file -> files.put(file.getName(),
						container.getBlobClient(file.getName()).downloadContent().toBytes()));
		}
		return files;
	}

	/** Null means that only the owner of the account has access. */
	public PublicAccessType publicAccess() {
		return container.getProperties().getBlobPublicAccess();
	}

}
