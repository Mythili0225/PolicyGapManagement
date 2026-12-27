package com.policygapmanagement.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** Simulated test report for one item of a response. Never changes. */
@Entity
@Immutable
@Table(name = "evidence")
public class Evidence {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "evidence_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "response_id", nullable = false, updatable = false)
	private Response response;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "item_id", nullable = false, updatable = false)
	private CorrectionItem item;

	@Column(name = "device_ref", nullable = false, updatable = false, length = 40)
	private String deviceRef;

	@Column(name = "tester", nullable = false, updatable = false, length = 120)
	private String tester;

	@Column(name = "tested_at", nullable = false, updatable = false)
	private Instant testedAt;

	@Column(name = "procedure", nullable = false, updatable = false, length = 500)
	private String procedure;

	@Column(name = "observed_value", nullable = false, updatable = false, length = 64)
	private String observedValue;

	@Column(name = "result", nullable = false, updatable = false, length = 300)
	private String result;

	@Column(name = "blob_key", nullable = false, updatable = false, length = 400)
	private String blobKey;

	/** For Hibernate. */
	protected Evidence() {
	}

	public Evidence(Response response, CorrectionItem item, String deviceRef, String tester, Instant testedAt,
			String procedure, String observedValue, String result, String blobKey) {
		this.response = response;
		this.item = item;
		this.deviceRef = deviceRef;
		this.tester = tester;
		this.testedAt = testedAt;
		this.procedure = procedure;
		this.observedValue = observedValue;
		this.result = result;
		this.blobKey = blobKey;
	}

	public Long getId() {
		return id;
	}

	public Response getResponse() {
		return response;
	}

	public CorrectionItem getItem() {
		return item;
	}

	public String getDeviceRef() {
		return deviceRef;
	}

	public String getTester() {
		return tester;
	}

	public Instant getTestedAt() {
		return testedAt;
	}

	public String getProcedure() {
		return procedure;
	}

	public String getObservedValue() {
		return observedValue;
	}

	public String getResult() {
		return result;
	}

	public String getBlobKey() {
		return blobKey;
	}

}
