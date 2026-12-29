package com.policygapmanagement;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.HashMap;
import java.util.Map;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Calls the running API like the page in a browser. Keeps the cookie itself, because Java would not send a
 * Secure cookie over HTTP.
 */
public final class Browser {

	public static final String SESSION = "/api/v1/session";

	private static final HttpClient HTTP = HttpClient.newHttpClient();

	public String sessionId;

	public String csrfToken;

	public String contentType = "application/json";

	private final int port;

	public Browser(int port) {
		this.port = port;
	}

	/** Reads the sign-in state and keeps its CSRF token, like the page does when it loads. */
	public JsonNode open() throws Exception {
		HttpResponse<String> response = send("GET", SESSION, null);
		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode state = json(response);
		csrfToken = state.get("csrfToken").asString();
		return state;
	}

	public HttpResponse<String> login(String loginName, String password) throws Exception {
		Map<String, String> body = new HashMap<>();
		body.put("loginName", loginName);
		body.put("password", password);
		return send("POST", SESSION, JsonMapper.shared().writeValueAsString(body));
	}

	public HttpResponse<String> send(String method, String path, String body) throws Exception {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
			.header("Accept", "text/html, application/json;q=0.5")
			.method(method, body == null ? BodyPublishers.noBody() : BodyPublishers.ofString(body));
		if (body != null) {
			request.header("Content-Type", contentType);
		}
		if (sessionId != null) {
			request.header("Cookie", "JSESSIONID=" + sessionId);
		}
		if (csrfToken != null) {
			request.header("X-CSRF-TOKEN", csrfToken);
		}
		HttpResponse<String> response = HTTP.send(request.build(), BodyHandlers.ofString());
		response.headers()
			.firstValue("Set-Cookie")
			.ifPresent(cookie -> sessionId = cookie.substring(cookie.indexOf('=') + 1, cookie.indexOf(';')));
		return response;
	}

	public static JsonNode json(HttpResponse<String> response) {
		return JsonMapper.shared().readTree(response.body());
	}

	public static void assertError(HttpResponse<String> response, int status, String code, String messageKey) {
		assertThat(response.statusCode()).as(response.body()).isEqualTo(status);
		assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/json");
		JsonNode error = json(response);
		assertThat(error.propertyNames()).containsExactlyInAnyOrder("code", "messageKey", "traceId");
		assertThat(error.get("code").asString()).isEqualTo(code);
		assertThat(error.get("messageKey").asString()).isEqualTo(messageKey);
		assertThat(error.get("traceId").asString()).isNotBlank();
	}

}
