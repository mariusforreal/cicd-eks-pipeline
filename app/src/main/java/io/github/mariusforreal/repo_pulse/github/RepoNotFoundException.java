package io.github.mariusforreal.repo_pulse.github;

public class RepoNotFoundException extends RuntimeException {

	public RepoNotFoundException(String owner, String name) {
		super("Repository " + owner + "/" + name + " was not found");
	}

}
