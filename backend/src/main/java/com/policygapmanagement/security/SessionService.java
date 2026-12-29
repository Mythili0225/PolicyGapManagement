package com.policygapmanagement.security;

import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.policygapmanagement.dto.LoginRequest;
import com.policygapmanagement.entity.Officer;
import com.policygapmanagement.repository.OfficerRepository;

/** Starts, reads and ends the officer's server-side session. */
@Service
public class SessionService {

	private static final int LONGEST_LOGIN_NAME = 80;

	private final AuthenticationManager authenticationManager;

	private final SessionAuthenticationStrategy sessionStrategy;

	private final SecurityContextRepository contexts;

	private final OfficerRepository officers;

	private final AuthenticationLog log;

	private final SecurityContextLogoutHandler logoutHandler = new SecurityContextLogoutHandler();

	public SessionService(AuthenticationManager authenticationManager, SessionAuthenticationStrategy sessionStrategy,
			SecurityContextRepository contexts, OfficerRepository officers, AuthenticationLog log) {
		this.authenticationManager = authenticationManager;
		this.sessionStrategy = sessionStrategy;
		this.contexts = contexts;
		this.officers = officers;
		this.log = log;
	}

	/** The signed-in officer. Ends the session if the account has been deactivated since. */
	public Optional<Officer> current(HttpServletRequest request, HttpServletResponse response) {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof OfficerDetails details)) {
			return Optional.empty();
		}
		Optional<Officer> officer = officers.findById(details.getOfficerId()).filter(Officer::isActive);
		if (officer.isEmpty()) {
			logoutHandler.logout(request, response, authentication);
			log.deactivated(details.getOfficerId(), request.getRemoteAddr());
		}
		return officer;
	}

	/** Every rejected sign-in throws the same kind of exception, whatever the reason. */
	public Officer login(LoginRequest login, HttpServletRequest request, HttpServletResponse response) {
		Authentication authentication = authenticate(login, request);
		long officerId = ((OfficerDetails) authentication.getPrincipal()).getOfficerId();
		Officer officer = officers.findById(officerId).orElseThrow();

		// Replaces the session ID and the CSRF token before the session gains any rights.
		sessionStrategy.onAuthentication(authentication, request, response);
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(authentication);
		SecurityContextHolder.setContext(context);
		contexts.saveContext(context, request, response);
		log.signedIn(officerId, request.getRemoteAddr());
		return officer;
	}

	private Authentication authenticate(LoginRequest login, HttpServletRequest request) {
		String loginName = login.loginName() == null ? "" : login.loginName().strip();
		boolean possible = !loginName.isEmpty() && loginName.length() <= LONGEST_LOGIN_NAME
				&& loginName.chars().noneMatch(Character::isISOControl);
		try {
			if (!possible || !StringUtils.hasLength(login.password())) {
				throw new BadCredentialsException("Unusable input");
			}
			return authenticationManager
				.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(loginName, login.password()));
		}
		catch (AuthenticationServiceException ex) {
			// A technical failure, not a rejected sign-in.
			throw ex;
		}
		catch (AuthenticationException ex) {
			Long officerId = possible ? officers.findByLoginNameAndActiveTrue(loginName).map(Officer::getId).orElse(null)
					: null;
			log.signInFailed(officerId, request.getRemoteAddr());
			throw ex;
		}
	}

	public void logout(HttpServletRequest request, HttpServletResponse response) {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		logoutHandler.logout(request, response, authentication);
		if (authentication != null && authentication.getPrincipal() instanceof OfficerDetails details) {
			log.signedOut(details.getOfficerId(), request.getRemoteAddr());
		}
	}

}
