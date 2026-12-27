package com.policygapmanagement.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/** Officer's review mark on a report. Shares its primary key with the evidence. */
@Entity
@Table(name = "evidence_review")
public class EvidenceReview {

	@Id
	@Column(name = "evidence_id")
	private Long id;

	@MapsId
	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "evidence_id", nullable = false, updatable = false)
	private Evidence evidence;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "officer_id", nullable = false, updatable = false)
	private Officer officer;

	@Column(name = "opened_at", nullable = false, updatable = false)
	private Instant openedAt;

	@Column(name = "reviewed_at")
	private Instant reviewedAt;

	/** For Hibernate. */
	protected EvidenceReview() {
	}

	public EvidenceReview(Evidence evidence, Officer officer, Instant openedAt) {
		this.evidence = evidence;
		this.officer = officer;
		this.openedAt = openedAt;
	}

	public void markReviewed(Instant reviewedAt) {
		this.reviewedAt = reviewedAt;
	}

	public Long getId() {
		return id;
	}

	public Evidence getEvidence() {
		return evidence;
	}

	public Officer getOfficer() {
		return officer;
	}

	public Instant getOpenedAt() {
		return openedAt;
	}

	public Instant getReviewedAt() {
		return reviewedAt;
	}

}
