package com.policygapmanagement.schema;

import java.net.http.HttpResponse;

import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.policygapmanagement.Browser;

import static com.policygapmanagement.Browser.json;
import static org.assertj.core.api.Assertions.assertThat;

/** Takes one review through its corrections over HTTP, always with the current revision. */
record OfficerActions(Browser browser, JdbcTemplate owner, long review) {

	/** Requests the correction of every gap and returns the ID of the request. */
	long request(String instructions) throws Exception {
		String body = JsonMapper.shared()
			.createObjectNode()
			.put("runId", latestRun())
			.put("ownerTeam", "IT")
			.put("dueDate", "2099-01-05")
			.put("instructions", instructions)
			.toString();
		return json(command("POST", "/api/v1/reviews/" + review + "/corrections", body, 201)).get("correctionId")
			.asLong();
	}

	JsonNode respond(long correction, String scenario) throws Exception {
		return json(command("POST", "/api/v1/corrections/" + correction + "/simulate",
				"{\"scenario\":\"" + scenario + "\"}", 201));
	}

	void returnToIt(JsonNode answer, String reason) throws Exception {
		command("POST", "/api/v1/responses/" + answer.get("responseId").asLong() + "/return",
				JsonMapper.shared().createObjectNode().put("reason", reason).toString(), 200);
	}

	/** Reviews every report of the response and accepts it. */
	void accept(JsonNode answer) throws Exception {
		for (JsonNode report : answer.get("evidenceIds")) {
			for (String action : new String[] { "OPEN", "REVIEW" }) {
				command("PUT", "/api/v1/evidence/" + report.asLong() + "/review", "{\"action\":\"" + action + "\"}",
						200);
			}
		}
		command("POST", "/api/v1/responses/" + answer.get("responseId").asLong() + "/accept", null, 201);
	}

	/** One request, answered completely and accepted. */
	void correctEverything() throws Exception {
		accept(respond(request("Fix all."), "ALL_FIXED"));
	}

	HttpResponse<String> approve() throws Exception {
		return approve(latestRun());
	}

	HttpResponse<String> approve(long run) throws Exception {
		browser.ifMatch = etag();
		return browser.send("POST", "/api/v1/reviews/" + review + "/approval",
				"{\"runId\":" + run + ",\"confirmed\":true}");
	}

	long latestRun() {
		return owner.queryForObject("select run_id from assessment where review_id = ? order by run_no desc limit 1",
				Long.class, review);
	}

	String etag() {
		return "\"" + owner.queryForObject("select revision from review where review_id = ?", Long.class, review)
				+ "\"";
	}

	private HttpResponse<String> command(String method, String path, String body, int status) throws Exception {
		browser.ifMatch = etag();
		HttpResponse<String> answer = browser.send(method, path, body);
		assertThat(answer.statusCode()).as(answer.body()).isEqualTo(status);
		return answer;
	}

}
