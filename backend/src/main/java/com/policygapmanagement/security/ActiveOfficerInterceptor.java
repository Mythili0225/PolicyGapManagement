package com.policygapmanagement.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Ends the session of an officer whose account has been deactivated since signing in. Runs before the request
 * is read, so nobody else reaches a controller.
 */
public class ActiveOfficerInterceptor implements HandlerInterceptor {

	private final SessionService sessions;

	public ActiveOfficerInterceptor(SessionService sessions) {
		this.sessions = sessions;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (sessions.current(request, response).isEmpty()) {
			throw new InsufficientAuthenticationException("No active officer");
		}
		return true;
	}

}
