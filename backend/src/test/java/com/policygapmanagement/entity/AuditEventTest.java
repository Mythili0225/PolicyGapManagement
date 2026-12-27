package com.policygapmanagement.entity;

import java.time.Instant;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.policygapmanagement.common.ActorType;
import com.policygapmanagement.common.AuditAction;
import com.policygapmanagement.common.AuditOutcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class AuditEventTest {

	@ParameterizedTest
	@EnumSource
	void onlyDraftsAreIncomplete(AuditAction action) {
		boolean draft = action == AuditAction.DRAFT_SAVED;
		AuditOutcome valid = draft ? AuditOutcome.INCOMPLETE : AuditOutcome.SUCCESS;
		AuditOutcome invalid = draft ? AuditOutcome.SUCCESS : AuditOutcome.INCOMPLETE;
		assertThat(event(action, valid).getOutcome()).isEqualTo(valid);
		assertThatIllegalArgumentException().isThrownBy(() -> event(action, invalid))
			.withMessageContaining(action.name());
	}

	private static AuditEvent event(AuditAction action, AuditOutcome outcome) {
		return new AuditEvent(null, null, ActorType.SYSTEM, action, Instant.EPOCH, outcome, null);
	}

}
