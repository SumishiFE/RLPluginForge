package rlpluginforge;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What a Plugin Hub pull request needs from the plugin's repository */
final class HubSubmission
{
	/** Why the repository isn't ready, empty if it is */
	final List<String> problems = new ArrayList<>();
	String repository;
	String commit;

	static HubSubmission read(File project)
	{
		HubSubmission result = new HubSubmission();
		try
		{
			if (!new File(project, ".git").exists())
			{
				result.problems.add("The project isn't a git repository of its own.");
				return result;
			}
			Git.Result head = Git.run(project, "rev-parse", "HEAD");
			if (!head.ok())
			{
				result.problems.add("Nothing has been committed yet.");
				return result;
			}
			result.commit = head.output.trim();
			Git.Result status = Git.run(project, "status", "--porcelain=v1", "-z", "--branch");
			if (!status.ok() || !Git.parseStatus(status.output).changes.isEmpty())
			{
				result.problems.add("There are changes which aren't committed.");
			}
			Git.Result origin = Git.run(project, "remote", "get-url", "origin");
			result.repository = origin.ok() ? cloneUrl(origin.output.trim()) : null;
			if (result.repository == null)
			{
				result.problems.add("The \"origin\" remote has to be a GitHub repository.");
			}
			// What git last saw on the remote, which a push updates
			Git.Result pushed = Git.run(project, "branch", "-r", "--list", "origin/*", "--contains", "HEAD");
			if (!pushed.ok() || pushed.output.trim().isEmpty())
			{
				result.problems.add("The latest commit hasn't been pushed.");
			}
		}
		catch (IOException e)
		{
			result.problems.add(e.getMessage());
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			result.problems.add("Interrupted");
		}
		return result;
	}

	/** The HTTPS clone address of a GitHub remote, without any sign in details, or null if it isn't one */
	static String cloneUrl(String remote)
	{
		Matcher match = Pattern.compile("^(?:https://(?:[^/@]*@)?github\\.com/|git@github\\.com:|ssh://git@github\\.com/)"
			+ "([\\w.-]+)/([\\w.-]+?)(?:\\.git)?/?$").matcher(remote);
		return match.find() ? "https://github.com/" + match.group(1) + "/" + match.group(2) + ".git" : null;
	}

	/** The name of the file to add under plugins/ */
	static String manifestName(String displayName)
	{
		return displayName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
	}

	String manifest()
	{
		return "repository=" + repository + "\ncommit=" + commit + "\n";
	}
}
