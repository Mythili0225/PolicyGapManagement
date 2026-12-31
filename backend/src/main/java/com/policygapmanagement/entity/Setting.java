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

/** Initial device value for one rule. A draft may be incomplete. Frozen after the first assessment. */
@Entity
@Table(name = "setting")
public class Setting {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "setting_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "review_id", nullable = false, updatable = false)
	private Review review;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "rule_id", nullable = false, updatable = false)
	private Rule rule;

	@Column(name = "observed_value", length = 64)
	private String observedValue;

	@Column(name = "source", length = 120)
	private String source;

	@Column(name = "observed_at")
	private Instant observedAt;

	/** For Hibernate. */
	protected Setting() {
	}

	public Setting(Review review, Rule rule) {
		this.review = review;
		this.rule = rule;
	}

	public void record(String observedValue, String source, Instant observedAt) {
		this.observedValue = observedValue;
		this.source = source;
		this.observedAt = observedAt;
	}

	/** Whether the value, its source and its time are known, so it can be compared. */
	public boolean isVerified() {
		return source != null && observedAt != null && rule.getControlCode().allowsObservation(observedValue);
	}

	public Long getId() {
		return id;
	}

	public Review getReview() {
		return review;
	}

	public Rule getRule() {
		return rule;
	}

	public String getObservedValue() {
		return observedValue;
	}

	public String getSource() {
		return source;
	}

	public Instant getObservedAt() {
		return observedAt;
	}

}
