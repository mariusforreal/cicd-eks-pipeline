package io.github.mariusforreal.repo_pulse.web;

import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.mariusforreal.repo_pulse.model.RepoSummary;
import io.github.mariusforreal.repo_pulse.service.RepoService;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@RestController
@Validated
@RequestMapping("/api/v1/repos")
public class RepoController {

	// GitHub owner: alphanumerics and single hyphens, up to 39 chars. Repository: alphanumerics, '.', '-', '_'.
	static final String OWNER = "^[A-Za-z0-9](?:[A-Za-z0-9]|-(?=[A-Za-z0-9])){0,38}$";
	static final String NAME = "^[A-Za-z0-9._-]{1,100}$";

	private final RepoService service;

	public RepoController(RepoService service) {
		this.service = service;
	}

	@GetMapping("/{owner}/{name}")
	public RepoSummary get(
			@PathVariable @Size(max = 39) @Pattern(regexp = OWNER, message = "is not a valid GitHub user or organisation name") String owner,
			@PathVariable @Pattern(regexp = NAME, message = "is not a valid GitHub repository name") String name) {
		if (name.equals(".") || name.equals("..")) {
			throw new IllegalArgumentException("Repository name must not be '.' or '..'");
		}
		return service.summarize(owner, name);
	}

}
