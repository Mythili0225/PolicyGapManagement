package com.policygapmanagement.entity;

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

import org.hibernate.annotations.Immutable;

import com.policygapmanagement.common.FindingOutcome;

/** Result for one control in one run. Never changes. */
@Entity
@Immutable
@Table(name = "finding")
public class Finding {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "finding_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "run_id", nullable = false, updatable = false)
	private Assessment assessment;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "setting_id", nullable = false, updatable = false)
	private Setting setting;

	@Column(name = "effective_value", nullable = false, updatable = false, length = 64)
	private String effectiveValue;

	@Enumerated(EnumType.STRING)
	@Column(name = "outcome", nullable = false, updatable = false, length = 16)
	private FindingOutcome outcome;

	@Column(name = "reason", updatable = false, length = 200)
	private String reason;

	/** For Hibernate. */
	protected Finding() {
	}

	public Finding(Assessment assessment, Setting setting, String effectiveValue, FindingOutcome outcome,
			String reason) {
		this.assessment = assessment;
		this.setting = setting;
		this.effectiveValue = effectiveValue;
		this.outcome = outcome;
		this.reason = reason;
	}

	public Long getId() {
		return id;
	}

	public Assessment getAssessment() {
		return assessment;
	}

	public Setting getSetting() {
		return setting;
	}

	public String getEffectiveValue() {
		return effectiveValue;
	}

	public FindingOutcome getOutcome() {
		return outcome;
	}

	public String getReason() {
		return reason;
	}

}
