package com.policygapmanagement.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import com.policygapmanagement.common.ResponseDecision;

/** Numbered, simulated IT response. The database rejects any change after a decision. */
@Entity
@Table(name = "response")
public class Response {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "response_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "correction_id", nullable = false, updatable = false)
	private Correction correction;

	@Column(name = "version", nullable = false, updatable = false)
	private int version;

	@Column(name = "submitted_at", nullable = false, updatable = false)
	private Instant submittedAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "decision", nullable = false, length = 16)
	private ResponseDecision decision;

	@Column(name = "return_reason", length = 500)
	private String returnReason;

	/** For Hibernate. */
	protected Response() {
	}

	public Response(Correction correction, int version, Instant submittedAt) {
		this.correction = correction;
		this.version = version;
		this.submittedAt = submittedAt;
		this.decision = ResponseDecision.PENDING;
	}

	public void accept() {
		this.decision = ResponseDecision.ACCEPTED;
	}

	public void returnToIt(String reason) {
		this.decision = ResponseDecision.RETURNED;
		this.returnReason = reason;
	}

	public Long getId() {
		return id;
	}

	public Correction getCorrection() {
		return correction;
	}

	public int getVersion() {
		return version;
	}

	public Instant getSubmittedAt() {
		return submittedAt;
	}

	public ResponseDecision getDecision() {
		return decision;
	}

	public String getReturnReason() {
		return returnReason;
	}

}
