package rlpluginforge;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Runs the installed git. Signing in is left to git and its credential manager. */
final class Git
{
	static final class Result
	{
		final int code;
		final String output;

		Result(int code, String output)
		{
			this.code = code;
			this.output = output;
		}

		boolean ok()
		{
			return code == 0;
		}
	}

	static final class Change
	{
		/** The two letters git status shows, eg " M", "A " or "??" */
		final String state;
		final String path;
		/** Where a renamed file was, or null */
		final String from;

		Change(String state, String path, String from)
		{
			this.state = state;
			this.path = path;
			this.from = from;
		}

		String description()
		{
			if (state.equals("??"))
			{
				return "New";
			}
			if (state.contains("U") || state.equals("AA") || state.equals("DD"))
			{
				return "Conflict";
			}
			if (state.indexOf('R') >= 0)
			{
				return "Renamed";
			}
			if (state.indexOf('D') >= 0)
			{
				return "Deleted";
			}
			return state.indexOf('A') >= 0 ? "Added" : "Modified";
		}
	}

	static final class Status
	{
		String branch = "";
		boolean hasUpstream;
		final List<Change> changes = new ArrayList<>();
	}

	/** The git program, or null if it isn't installed */
	static String executable()
	{
		List<String> places = new ArrayList<>();
		String path = System.getenv("PATH");
		String name = System.getProperty("os.name").startsWith("Windows") ? "git.exe" : "git";
		if (path != null)
		{
			for (String dir : path.split(File.pathSeparator))
			{
				places.add(new File(dir, name).getPath());
			}
		}
		// Installed after the IDE started, so not on its PATH yet
		places.add("C:\\Program Files\\Git\\cmd\\git.exe");
		places.add(System.getenv("LOCALAPPDATA") + "\\Programs\\Git\\cmd\\git.exe");
		return places.stream().filter(p -> new File(p).isFile()).findFirst().orElse(null);
	}

	static Result run(File project, String... arguments) throws IOException, InterruptedException
	{
		String git = executable();
		if (git == null)
		{
			throw new IOException("Git is not installed");
		}
		List<String> command = new ArrayList<>();
		// fsmonitor would let a repository's settings start a program just by being looked at
		Collections.addAll(command, git, "-c", "core.fsmonitor=false", "-c", "core.quotepath=false");
		command.addAll(Arrays.asList(arguments));

		File output = File.createTempFile("rlpf-git", ".txt");
		try
		{
			ProcessBuilder builder = new ProcessBuilder(command).directory(project)
				.redirectErrorStream(true).redirectOutput(output);
			// There's no terminal to type into; the credential manager shows its own window
			builder.environment().put("GIT_TERMINAL_PROMPT", "0");
			Process process = builder.start();
			process.getOutputStream().close();
			if (!process.waitFor(5, TimeUnit.MINUTES))
			{
				process.descendants().forEach(ProcessHandle::destroyForcibly);
				process.destroyForcibly();
				throw new IOException("Git took too long and was stopped");
			}
			return new Result(process.exitValue(),
				new String(Files.readAllBytes(output.toPath()), StandardCharsets.UTF_8));
		}
		finally
		{
			output.delete();
		}
	}

	/** Reads the output of status --porcelain=v1 -z --branch */
	static Status parseStatus(String output)
	{
		Status status = new Status();
		String[] records = output.split("\0");
		for (int i = 0; i < records.length; i++)
		{
			String record = records[i];
			if (record.startsWith("## "))
			{
				String head = record.substring(3).replaceFirst("^No commits yet on ", "");
				int dots = head.indexOf("...");
				status.hasUpstream = dots >= 0;
				status.branch = dots >= 0 ? head.substring(0, dots) : head;
				if (dots >= 0 && head.contains("["))
				{
					status.hasUpstream = !head.contains("[gone]");
				}
			}
			else if (record.length() > 3)
			{
				String state = record.substring(0, 2);
				String from = state.indexOf('R') >= 0 || state.indexOf('C') >= 0 ? records[++i] : null;
				status.changes.add(new Change(state, record.substring(3), from));
			}
		}
		return status;
	}

	/** Names which could be read as options are refused */
	static boolean safeArgument(String value)
	{
		return value != null && !value.trim().isEmpty() && !value.startsWith("-");
	}
}
