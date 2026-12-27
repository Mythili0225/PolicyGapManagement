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

import com.policygapmanagement.common.ComparisonOperator;
import com.policygapmanagement.common.ControlCode;

/** Required control of a policy. Preloaded, and editable until a review confirms the policy. */
@Entity
@Table(name = "rule")
public class Rule {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "rule_id")
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "policy_id", nullable = false, updatable = false)
	private Policy policy;

	@Enumerated(EnumType.STRING)
	@Column(name = "control_code", nullable = false, updatable = false, length = 16)
	private ControlCode controlCode;

	@Column(name = "clause", nullable = false, length = 200)
	private String clause;

	@Enumerated(EnumType.STRING)
	@Column(name = "operator", nullable = false, length = 8)
	private ComparisonOperator operator;

	@Column(name = "target_value", nullable = false, length = 32)
	private String targetValue;

	@Column(name = "unit", length = 16)
	private String unit;

	/** For Hibernate. */
	protected Rule() {
	}

	/** The database rejects this once any review has confirmed the policy. */
	public void edit(String clause, ComparisonOperator operator, String targetValue, String unit) {
		this.clause = clause;
		this.operator = operator;
		this.targetValue = targetValue;
		this.unit = unit;
	}

	public Long getId() {
		return id;
	}

	public Policy getPolicy() {
		return policy;
	}

	public ControlCode getControlCode() {
		return controlCode;
	}

	public String getClause() {
		return clause;
	}

	public ComparisonOperator getOperator() {
		return operator;
	}

	public String getTargetValue() {
		return targetValue;
	}

	public String getUnit() {
		return unit;
	}

}
