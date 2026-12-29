package com.policygapmanagement.controller;

import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.policygapmanagement.dto.LoginRequest;
import com.policygapmanagement.dto.LoginResponse;
import com.policygapmanagement.dto.OfficerResponse;
import com.policygapmanagement.dto.SessionResponse;
import com.policygapmanagement.entity.Officer;
import com.policygapmanagement.security.SessionService;

/** Sign-in state, sign-in and sign-out (A01 to A03). */
@RestController
@RequestMapping("/api/v1/session")
public class SessionController {

	private final SessionService sessions;

	public SessionController(SessionService sessions) {
		this.sessions = sessions;
	}

	/** Public. Also the way to get a CSRF token before signing in and after signing out. */
	@GetMapping
	SessionResponse current(HttpServletRequest request, HttpServletResponse response) {
		Optional<Officer> officer = sessions.current(request, response);
		return new SessionResponse(officer.isPresent(), csrfToken(request),
				officer.map(OfficerResponse::of).orElse(null));
	}

	@PostMapping
	LoginResponse login(@RequestBody LoginRequest login, HttpServletRequest request, HttpServletResponse response) {
		Officer officer = sessions.login(login, request, response);
		return new LoginResponse(OfficerResponse.of(officer), csrfToken(request));
	}

	@DeleteMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void logout(HttpServletRequest request, HttpServletResponse response) {
		sessions.logout(request, response);
	}

	/** Read last, because signing in or ending a session replaces the token. */
	private static String csrfToken(HttpServletRequest request) {
		return ((CsrfToken) request.getAttribute(CsrfToken.class.getName())).getToken();
	}

}
