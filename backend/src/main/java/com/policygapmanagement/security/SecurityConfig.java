package com.policygapmanagement.security;

import java.util.List;

import jakarta.servlet.DispatcherType;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

import com.policygapmanagement.common.OfficerRole;
import com.policygapmanagement.exception.ApiErrors;
import com.policygapmanagement.exception.ErrorCode;

/**
 * Access rules. Only the health check, the sign-in state and sign-in are public. Every write needs the CSRF
 * token in the X-CSRF-TOKEN header, including sign-in and sign-out.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

	private static final String SESSION = "/api/v1/session";

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, CsrfTokenRepository csrfTokens,
			SecurityContextRepository contexts, ApiErrors errors) throws Exception {
		return http
			.authorizeHttpRequests(requests -> requests
				// Lets the container render an error without replacing its status with 401.
				.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
				.requestMatchers(HttpMethod.GET, "/actuator/health", SESSION).permitAll()
				.requestMatchers(HttpMethod.POST, SESSION).permitAll()
				.requestMatchers("/api/**").hasRole(OfficerRole.SECURITY_OFFICER.name())
				.anyRequest().authenticated())
			.csrf(csrf -> csrf.csrfTokenRepository(csrfTokens))
			.securityContext(context -> context.securityContextRepository(contexts))
			.exceptionHandling(handling -> handling
				.authenticationEntryPoint(entryPoint(errors))
				.accessDeniedHandler(accessDeniedHandler(errors)))
			// SessionController signs out. The default would add /logout with a redirect to a login page.
			.logout(AbstractHttpConfigurer::disable)
			// Rejected requests are not repeated after sign-in, so they need no session.
			.requestCache(AbstractHttpConfigurer::disable)
			.build();
	}

	@Bean
	CsrfTokenRepository csrfTokenRepository() {
		return new HttpSessionCsrfTokenRepository();
	}

	@Bean
	SecurityContextRepository securityContextRepository() {
		return new HttpSessionSecurityContextRepository();
	}

	/** Runs at sign-in: a new session ID against session fixation, and a new CSRF token. */
	@Bean
	SessionAuthenticationStrategy sessionAuthenticationStrategy(CsrfTokenRepository csrfTokens) {
		return new CompositeSessionAuthenticationStrategy(
				List.of(new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(csrfTokens)));
	}

	private static AuthenticationEntryPoint entryPoint(ApiErrors errors) {
		return (request, response, ex) -> errors.write(ErrorCode.AUTH, request, response);
	}

	/**
	 * The CSRF check runs before the access rules. An expired session has lost its token too, so without this
	 * distinction a write would be reported as DENIED instead of AUTH.
	 */
	private static AccessDeniedHandler accessDeniedHandler(ApiErrors errors) {
		return (request, response, ex) -> {
			boolean signedIn = SecurityContextHolder.getContext().getAuthentication() != null;
			boolean signingIn = HttpMethod.POST.matches(request.getMethod()) && SESSION.equals(request.getRequestURI());
			errors.write(signedIn || signingIn ? ErrorCode.DENIED : ErrorCode.AUTH, request, response);
		};
	}

}
