package com.policygapmanagement.entity;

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

/** One gap in a correction request. Never changes. */
@Entity
@Immutable
@Table(name = "correction_item")
public class CorrectionItem {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "item_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "correction_id", nullable = false, updatable = false)
	private Correction correction;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "finding_id", nullable = false, updatable = false)
	private Finding finding;

	@Column(name = "requested_value", nullable = false, updatable = false, length = 32)
	private String requestedValue;

	/** For Hibernate. */
	protected CorrectionItem() {
	}

	public CorrectionItem(Correction correction, Finding finding, String requestedValue) {
		this.correction = correction;
		this.finding = finding;
		this.requestedValue = requestedValue;
	}

	public Long getId() {
		return id;
	}

	public Correction getCorrection() {
		return correction;
	}

	public Finding getFinding() {
		return finding;
	}

	public String getRequestedValue() {
		return requestedValue;
	}

}
