package rlpluginforge;

import com.google.gson.JsonObject;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.SwingUtilities;
import static rlpluginforge.JavaLanguageService.map;

/** What agents can do in the IDE. */
final class IdeTools
{
	private final Supplier<File> project;
	private final EditorTabs editors;
	private final JavaLanguageService java;
	private final ConsolePanel console;
	private final Supplier<IdIndex> ids;
	/** Starts the client the same way the Run button does, so it can be reloaded */
	private final java.util.function.Consumer<File> runClient;

	IdeTools(Supplier<File> project, EditorTabs editors, JavaLanguageService java, ConsolePanel console,
		Supplier<IdIndex> ids, java.util.function.Consumer<File> runClient)
	{
		this.runClient = runClient;
		this.project = project;
		this.editors = editors;
		this.java = java;
		this.console = console;
		this.ids = ids;
	}

	List<McpServer.Tool> tools()
	{
		return Arrays.asList(
			new McpServer.Tool("get_ide_state",
				"The open project, open files, the file and line the user is looking at, their selected text, "
					+ "and which files have unsaved changes (disk content is older than the editor for those).",
				schema(map()), a -> onUi(this::state)),
			new McpServer.Tool("open_file",
				"Show a file from the project to the user, at a line.",
				schema(map("path", type("string"), "line", type("integer")), "path"),
				a -> onUi(() -> open(a))),
			new McpServer.Tool("get_diagnostics",
				"Current Java compile errors and warnings from the IDE's language server.",
				schema(map()), a -> onUi(this::diagnostics)),
			new McpServer.Tool("search_runelite_ids",
				"Search net.runelite.api.gameval constants (items, NPCs, objects, animations, varbits, "
					+ "interfaces) by in-game name, constant name or number.",
				schema(map("query", type("string"),
					"type", map("type", "string", "description", "Class to search, eg ItemID or NpcID")), "query"),
				this::searchIds),
			new McpServer.Tool("run_gradle",
				"Start a Gradle task in the IDE console, where the user can watch it. 'run' launches RuneLite. "
					+ "Returns at once; read progress with get_console_output.",
				schema(map("task", map("type", "string", "enum", new String[]{"build", "test", "run"})), "task"),
				a -> onUi(() -> gradle(a))),
			new McpServer.Tool("check_plugin_hub_rules",
				"Search the plugin as saved on disk for things the Plugin Hub rejects. Run it before suggesting "
					+ "the plugin is ready to submit. Passing doesn't mean it will be accepted.",
				schema(map()), a -> checkHub()),
			new McpServer.Tool("get_console_output",
				"The last lines of the IDE console, and whether the task is still running.",
				schema(map("lines", type("integer"))),
				a -> onUi(() -> output(a))));
	}

	private String state()
	{
		StringBuilder out = new StringBuilder("Project: " + requireProject() + "\n");
		for (EditorTabs.Editor e : editors.editors())
		{
			out.append("Open: ").append(e.file != null ? e.file.getPath() : e.name + " (library, read only)")
				.append(e.dirty ? " [unsaved changes]" : "").append('\n');
		}
		EditorTabs.Editor current = editors.current();
		if (current != null)
		{
			out.append("Active: ").append(current.file != null ? current.file.getPath() : current.name)
				.append(" line ").append(current.text.getCaretLineNumber() + 1).append('\n');
			String selected = current.text.getSelectedText();
			if (selected != null)
			{
				out.append("Selected text:\n").append(selected).append('\n');
			}
		}
		return out.toString();
	}

	private String open(JsonObject arguments)
	{
		File root = requireProject();
		File file = new File(arguments.get("path").getAsString());
		if (!file.isAbsolute())
		{
			file = new File(root, file.getPath());
		}
		try
		{
			if (!file.getCanonicalFile().toPath().startsWith(root.getCanonicalFile().toPath()) || !file.isFile())
			{
				throw new IllegalArgumentException("Not a file in the project: " + file);
			}
		}
		catch (IOException e)
		{
			throw new IllegalArgumentException(e.getMessage());
		}
		editors.openAt(file, arguments.has("line") ? arguments.get("line").getAsInt() : 1);
		return "Opened " + file;
	}

	private String diagnostics()
	{
		if (!java.isReady())
		{
			return "The Java language server isn't ready, so there are no results yet.";
		}
		StringBuilder out = new StringBuilder();
		java.diagnostics().forEach((path, list) -> list.forEach(d -> out.append(path).append(':')
			.append(d.line + 1).append(d.severity == 1 ? ": error: " : ": warning: ").append(d.message).append('\n')));
		return out.length() == 0 ? "No errors or warnings reported." : out.toString();
	}

	private String searchIds(JsonObject arguments)
	{
		IdIndex index = onUi(() -> ids.get());
		if (index == null)
		{
			throw new IllegalStateException("IDs aren't loaded");
		}
		List<String> lines = new ArrayList<>();
		for (IdIndex.Entry e : index.search(arguments.get("query").getAsString(),
			arguments.has("type") ? arguments.get("type").getAsString() : null, 50))
		{
			lines.add(e.reference + " = " + e.value + (e.label.isEmpty() ? "" : "  // " + e.label));
		}
		return lines.isEmpty() ? "No matches." : String.join("\n", lines);
	}

	/** Reads files, so stays off the Swing thread */
	private String checkHub()
	{
		File root = onUi(this::requireProject);
		try
		{
			StringBuilder out = new StringBuilder("Rules as of " + HubCheck.CHECKED + ". Sources: " + HubCheck.HUB
				+ " " + HubCheck.REJECTED + " " + HubCheck.JAGEX + "\n");
			List<HubCheck.Finding> findings = HubCheck.check(root);
			findings.forEach(f -> out.append(f).append('\n'));
			out.append(findings.isEmpty() ? "Nothing found. " : "").append("The user still has to complete the "
				+ "checklist in the Plugin Hub check window.");
			return out.toString();
		}
		catch (IOException e)
		{
			throw new IllegalStateException(e.toString());
		}
	}

	private String gradle(JsonObject arguments)
	{
		String task = arguments.get("task").getAsString();
		// Only these, the name goes on a command line
		if (!Arrays.asList("build", "test", "run").contains(task))
		{
			throw new IllegalArgumentException("Task must be build, test or run");
		}
		if (console.isRunning())
		{
			throw new IllegalStateException("A task is already running");
		}
		if (task.equals("run"))
		{
			runClient.accept(requireProject());
		}
		else
		{
			console.start(requireProject(), task);
		}
		return "Started gradlew " + task + ". Unsaved editor changes were not included.";
	}

	private String output(JsonObject arguments)
	{
		int wanted = Math.max(1, Math.min(500, arguments.has("lines") ? arguments.get("lines").getAsInt() : 80));
		String[] lines = console.text().split("\n");
		return (console.isRunning() ? "[still running]\n" : "[idle]\n")
			+ String.join("\n", Arrays.copyOfRange(lines, Math.max(0, lines.length - wanted), lines.length));
	}

	private File requireProject()
	{
		File root = project.get();
		if (root == null)
		{
			throw new IllegalStateException("No project is open");
		}
		return root;
	}

	/** Tools are called on server threads, but the IDE may only be touched from the Swing thread */
	private static <T> T onUi(Supplier<T> supplier)
	{
		AtomicReference<T> result = new AtomicReference<>();
		AtomicReference<RuntimeException> failure = new AtomicReference<>();
		try
		{
			SwingUtilities.invokeAndWait(() ->
			{
				try
				{
					result.set(supplier.get());
				}
				catch (RuntimeException e)
				{
					failure.set(e);
				}
			});
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted");
		}
		catch (java.lang.reflect.InvocationTargetException e)
		{
			throw new IllegalStateException(e.getCause().toString());
		}
		if (failure.get() != null)
		{
			throw failure.get();
		}
		return result.get();
	}

	private static java.util.Map<String, Object> type(String type)
	{
		return map("type", type);
	}

	private static java.util.Map<String, Object> schema(java.util.Map<String, Object> properties, String... required)
	{
		return map("type", "object", "properties", properties, "required", required);
	}
}
