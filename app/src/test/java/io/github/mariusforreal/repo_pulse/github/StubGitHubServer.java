package io.github.mariusforreal.repo_pulse.github;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import io.github.mariusforreal.repo_pulse.config.AppConfig;
import io.github.mariusforreal.repo_pulse.config.GitHubProperties;

/** A local HTTP server that stands in for api.github.com, so the real HTTP client is exercised. */
final class StubGitHubServer implements AutoCloseable {

	static final String REPO_JSON = """
			{"full_name":"octo/demo","description":"A demo","html_url":"https://github.com/octo/demo",
			 "language":"Java","stargazers_count":42,"forks_count":7,"open_issues_count":3,"subscribers_count":5,
			 "license":{"spdx_id":"MIT","name":"MIT License"},"topics":["a","b"],
			 "created_at":"2020-01-01T00:00:00Z","pushed_at":"2026-12-01T00:00:00Z","archived":false,"fork":false,
			 "some_field_we_do_not_use":123}""";

	@FunctionalInterface
	interface Responder {
		void respond(HttpExchange exchange) throws IOException;
	}

	private final HttpServer server;
	final AtomicReference<String> lastAuthorization = new AtomicReference<>();
	volatile Responder responder = exchange -> reply(exchange, 200, "{}");

	StubGitHubServer() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
			responder.respond(exchange);
		});
		server.start();
	}

	GitHubRestRepoSource source(String token, Duration readTimeout) {
		String base = "http://127.0.0.1:" + server.getAddress().getPort();
		GitHubProperties props = new GitHubProperties(base, token, Duration.ofSeconds(1), readTimeout);
		return new GitHubRestRepoSource(new AppConfig().githubRestClient(props));
	}

	static boolean isLanguages(HttpExchange exchange) {
		return exchange.getRequestURI().getPath().endsWith("/languages");
	}

	static void reply(HttpExchange exchange, int status, String body, String... headers) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().add("Content-Type", "application/json");
		for (int i = 0; i + 1 < headers.length; i += 2) {
			exchange.getResponseHeaders().add(headers[i], headers[i + 1]);
		}
		exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
		if (bytes.length > 0) {
			exchange.getResponseBody().write(bytes);
		}
		exchange.close();
	}

	@Override
	public void close() {
		server.stop(0);
	}

}
