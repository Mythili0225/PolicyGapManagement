package com.policygapmanagement.service;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.policygapmanagement.common.ComparisonOperator;
import com.policygapmanagement.common.ControlCode;
import com.policygapmanagement.common.FindingOutcome;

import static org.assertj.core.api.Assertions.assertThat;

class AssessmentServiceTest {

	@ParameterizedTest
	@CsvSource({ "EQ,BLOCKED,BLOCKED,PASS", "EQ,BLOCKED,ALLOWED,GAP", "EQ,ALLOWED,BLOCKED,GAP",
			"EQ,ENABLED,DISABLED,GAP", "LTE,5,1,PASS", "LTE,5,5,PASS", "LTE,5,6,GAP", "LTE,10,9,PASS",
			"LTE,9,10,GAP", "LTE,60,99999999999999999999999999,GAP" })
	void comparesAnObservationWithItsTarget(ComparisonOperator operator, String target, String observed,
			FindingOutcome outcome) {
		assertThat(AssessmentService.evaluate(operator, target, observed)).isEqualTo(outcome);
	}

	@ParameterizedTest
	@CsvSource(value = { "USB,ALLOWED,true", "USB,BLOCKED,true", "USB,ENABLED,false", "MAIL,blocked,false",
			"LOCK,1,true", "LOCK,61,true", "LOCK,0,false", "LOCK,-1,false", "LOCK,05,false", "LOCK,5.5,false",
			"LOCK,NULL,false", "DISK,DISABLED,true", "DISK,ALLOWED,false", "FIREWALL,ENABLED,true",
			"FIREWALL,'',false" }, nullValues = "NULL")
	void knowsWhichObservationsCanBeCompared(ControlCode control, String value, boolean valid) {
		assertThat(control.allowsObservation(value)).isEqualTo(valid);
	}

}
