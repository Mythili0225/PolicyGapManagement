package com.policygapmanagement.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.policygapmanagement.security.ActiveOfficerInterceptor;
import com.policygapmanagement.security.SessionService;

/** Checks the officer's account on every API call except the public session endpoints. */
@Configuration(proxyBeanMethods = false)
public class WebConfig implements WebMvcConfigurer {

	private final SessionService sessions;

	public WebConfig(SessionService sessions) {
		this.sessions = sessions;
	}

	@Override
	public void addInterceptors(InterceptorRegistry registry) {
		registry.addInterceptor(new ActiveOfficerInterceptor(sessions))
			.addPathPatterns("/api/**")
			.excludePathPatterns("/api/v1/session");
	}

}
