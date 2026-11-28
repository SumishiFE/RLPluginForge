package rlpluginforge;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.SwingUtilities;

/**
 * Updates the plugin inside a running developer client: Run attaches a helper to the client, then Reload
 * compiles and tells the helper to swap the plugin. Call from the Swing thread.
 */
final class LiveReload
{
	/** Adds the helper to the project's run task, without editing the project */
	private static final String INIT_SCRIPT = String.join("\n",
		"def agent = System.getenv('RLPF_AGENT')",
		"if (agent) {",
		"	allprojects {",
		"		tasks.withType(JavaExec).configureEach {",
		"			if (name == 'run') {",
		"				jvmArgs('-javaagent:' + agent)",
		"			}",
		"		}",
		"	}",
		"}",
		"");

	private final ConsolePanel console;
	/** Where the helper in the running client says how to reach it */
	private final Path portFile = JavaLanguageService.HOME.resolve("reload-" + ProcessHandle.current().pid() + ".txt");
	private boolean busy;

	LiveReload(ConsolePanel console)
	{
		this.console = console;
		portFile.toFile().deleteOnExit();
	}

	/** Starts the client with the helper attached. */
	void run(File project)
	{
		List<String> arguments = new ArrayList<>();
		Map<String, String> environment = new HashMap<>();
		try
		{
			Files.createDirectories(JavaLanguageService.HOME);
			Files.deleteIfExists(portFile);
			Path agent = JavaLanguageService.HOME.resolve("reload-agent.jar");
			try (InputStream in = LiveReload.class.getResourceAsStream("/rlpluginforge/reload-agent.jar"))
			{
				Files.copy(in, agent, StandardCopyOption.REPLACE_EXISTING);
			}
			catch (IOException e)
			{
				// Another client is using it, and the existing copy will do
				if (!Files.isRegularFile(agent))
				{
					throw e;
				}
			}
			Path script = JavaLanguageService.HOME.resolve("reload.gradle");
			Files.writeString(script, INIT_SCRIPT);
			arguments.addAll(Arrays.asList("--init-script", script.toString()));
			environment.put("RLPF_AGENT", agent + "=" + portFile);
		}
		catch (IOException | NullPointerException e)
		{
			console.log("Live reload is unavailable: " + e);
		}
		console.start(project, "run", arguments, environment);
	}

	boolean isBusy()
	{
		return busy;
	}

	/** Compiles the project and swaps the result into the running client. */
	void reload(File project)
	{
		if (busy || !console.isRunning())
		{
			return;
		}
		if (!Files.isRegularFile(portFile))
		{
			console.log("Reload: the client hasn't started yet. Use Run RuneLite in this window, then try again.");
			return;
		}
		busy = true;
		console.log("Reload: compiling...");
		Thread worker = new Thread(() ->
		{
			try
			{
				if (compile(project))
				{
					log("Reload: " + send(project));
				}
				else
				{
					log("Reload: not applied, fix the compile errors first. The client still has the old version.");
				}
			}
			catch (IOException e)
			{
				log("Reload failed: " + e.getMessage());
			}
			catch (InterruptedException e)
			{
				Thread.currentThread().interrupt();
			}
			finally
			{
				SwingUtilities.invokeLater(() -> busy = false);
			}
		}, "live-reload");
		worker.setDaemon(true);
		worker.start();
	}

	private boolean compile(File project) throws IOException, InterruptedException
	{
		boolean windows = System.getProperty("os.name").startsWith("Windows");
		List<String> command = new ArrayList<>(windows
			? Arrays.asList("cmd.exe", "/c", ".\\gradlew.bat")
			: Arrays.asList("sh", "gradlew"));
		command.addAll(Arrays.asList("--console=plain", "-q", "classes"));
		Process process = new ProcessBuilder(command).directory(project).redirectErrorStream(true).start();
		try (BufferedReader out = new BufferedReader(
			new InputStreamReader(process.getInputStream(), java.nio.charset.Charset.defaultCharset())))
		{
			String line;
			while ((line = out.readLine()) != null)
			{
				log(line);
			}
		}
		return process.waitFor() == 0;
	}

	private String send(File project) throws IOException
	{
		List<String> address = Files.readAllLines(portFile);
		try (Socket socket = new Socket())
		{
			socket.connect(new InetSocketAddress("127.0.0.1", Integer.parseInt(address.get(0))), 5000);
			socket.setSoTimeout(60_000);
			PrintWriter out = new PrintWriter(socket.getOutputStream(), false, StandardCharsets.UTF_8);
			out.println(address.get(1));
			out.println(new File(project, "build/classes/java/main").getAbsolutePath());
			out.println(new File(project, "build/resources/main").getAbsolutePath());
			out.println();
			out.flush();
			String reply = new BufferedReader(
				new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
			if (reply == null)
			{
				throw new IOException("the client didn't answer");
			}
			if (!reply.startsWith("OK "))
			{
				throw new IOException(reply.replaceFirst("^ERROR ", ""));
			}
			return reply.substring(3);
		}
	}

	private void log(String line)
	{
		SwingUtilities.invokeLater(() -> console.log(line));
	}
}
