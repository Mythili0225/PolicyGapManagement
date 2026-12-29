package com.policygapmanagement.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Security log of sign-ins and sign-outs. These are not review events, so they do not go into audit_event.
 *
 * <p>
 * Names the officer by ID only. The login name as typed is never logged, because people sometimes type their
 * password into that field.
 */
@Component
public class AuthenticationLog {

	private static final Logger log = LoggerFactory.getLogger(AuthenticationLog.class);

	void signedIn(long officerId, String address) {
		log.info("event=SIGN_IN outcome=SUCCESS officer={} address={}", officerId, address);
	}

	/** The officer is null if no active account has the name. */
	void signInFailed(Long officerId, String address) {
		log.warn("event=SIGN_IN outcome=FAILURE officer={} address={}", officerId == null ? "unknown" : officerId,
				address);
	}

	void signedOut(long officerId, String address) {
		log.info("event=SIGN_OUT outcome=SUCCESS officer={} address={}", officerId, address);
	}

	void deactivated(long officerId, String address) {
		log.warn("event=SESSION_ENDED outcome=INACTIVE_ACCOUNT officer={} address={}", officerId, address);
	}

}
