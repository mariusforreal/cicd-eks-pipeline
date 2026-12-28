package io.github.mariusforreal.repo_pulse.web;

import java.net.InetAddress;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Tells the UI which version and which pod is answering, so a rolling deploy is visible from the browser. */
@RestController
public class InfoController {

	private final String version;
	private final String commit;
	private final String hostname;

	public InfoController(@Value("${repopulse.version:dev}") String version,
			@Value("${repopulse.commit:unknown}") String commit) {
		this.version = version;
		this.commit = commit;
		this.hostname = resolveHostname();
	}

	@GetMapping("/api/v1/info")
	public Map<String, String> info() {
		Map<String, String> info = new LinkedHashMap<>();
		info.put("name", "repo-pulse");
		info.put("version", version);
		info.put("commit", commit);
		info.put("instance", hostname);
		return info;
	}

	private static String resolveHostname() {
		String fromEnv = System.getenv("HOSTNAME");
		if (fromEnv != null && !fromEnv.isBlank()) {
			return fromEnv;
		}
		try {
			return InetAddress.getLocalHost().getHostName();
		} catch (Exception e) {
			return "unknown";
		}
	}

}
