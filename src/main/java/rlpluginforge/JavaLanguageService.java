package rlpluginforge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.swing.SwingUtilities;

/**
 * Runs the Eclipse JDT language server for one project. Call from the Swing thread; listeners are
 * called on it too.
 */
final class JavaLanguageService
{
	static final class Diagnostic
	{
		final int line;
		final int column;
		final int endLine;
		final int endColumn;
		/** 1 is an error, 2 a warning */
		final int severity;
		final String message;

		Diagnostic(JsonObject json)
		{
			JsonObject range = json.getAsJsonObject("range");
			line = range.getAsJsonObject("start").get("line").getAsInt();
			column = range.getAsJsonObject("start").get("character").getAsInt();
			endLine = range.getAsJsonObject("end").get("line").getAsInt();
			endColumn = range.getAsJsonObject("end").get("character").getAsInt();
			severity = json.has("severity") ? json.get("severity").getAsInt() : 1;
			message = json.get("message").getAsString();
		}
	}

	static final Path HOME = Paths.get(System.getProperty("user.home"), ".rlpluginforge");

	private final Map<Path, List<Diagnostic>> diagnostics = new LinkedHashMap<>();
	private final Map<Path, Integer> versions = new HashMap<>();
	private final List<Runnable> diagnosticListeners = new ArrayList<>();
	private java.util.function.Consumer<String> statusListener = s -> {};
	private LspClient client;
	private final List<String> tokenTypes = new ArrayList<>();
	private final List<String> tokenModifiers = new ArrayList<>();
	private boolean ready;
	/** Whether the server has finished loading the project */
	private boolean imported;
	/** Documents opened before the server was ready */
	private final Map<Path, String> waiting = new LinkedHashMap<>();

	void onDiagnostics(Runnable listener)
	{
		diagnosticListeners.add(listener);
	}

	void onStatus(java.util.function.Consumer<String> listener)
	{
		statusListener = listener;
	}

	boolean isReady()
	{
		return ready;
	}

	Map<Path, List<Diagnostic>> diagnostics()
	{
		return Collections.unmodifiableMap(diagnostics);
	}

	List<Diagnostic> diagnostics(File file)
	{
		return diagnostics.getOrDefault(key(file), Collections.emptyList());
	}

	void start(File project)
	{
		stop();
		try
		{
			Path server = HOME.resolve("jdtls");
			Path launcher = null;
			if (Files.isDirectory(server.resolve("plugins")))
			{
				try (Stream<Path> files = Files.list(server.resolve("plugins")))
				{
					launcher = files.filter(p -> p.getFileName().toString().startsWith("org.eclipse.equinox.launcher_"))
						.findFirst().orElse(null);
				}
			}
			if (launcher == null)
			{
				statusListener.accept("Autocomplete off: language server not found in " + server);
				return;
			}
			int needed = requiredJava(server);
			String java = findJava(needed);
			if (java == null)
			{
				statusListener.accept("Autocomplete off: this language server needs JDK " + needed + " or newer");
				return;
			}

			String os = System.getProperty("os.name").toLowerCase();
			String config = os.startsWith("windows") ? "config_win" : os.startsWith("mac") ? "config_mac" : "config_linux";
			Path workspace = HOME.resolve("workspaces").resolve(
				project.getName() + "-" + Integer.toHexString(project.getAbsolutePath().toLowerCase().hashCode()));
			Files.createDirectories(workspace);

			List<String> command = new ArrayList<>();
			Collections.addAll(command, java,
				"-Declipse.application=org.eclipse.jdt.ls.core.id1",
				"-Dosgi.bundles.defaultStartLevel=4",
				"-Declipse.product=org.eclipse.jdt.ls.core.product",
				// Keeps .project and .classpath out of the user's plugin
				"-Djava.import.generatesMetadataFilesAtProjectRoot=false",
				"-Xmx1G",
				"--add-modules=ALL-SYSTEM",
				"--add-opens", "java.base/java.util=ALL-UNNAMED",
				"--add-opens", "java.base/java.lang=ALL-UNNAMED");
			File lombok = findLombok();
			if (lombok != null)
			{
				command.add("-javaagent:" + lombok.getAbsolutePath());
			}
			Collections.addAll(command, "-jar", launcher.toString(),
				"-configuration", server.resolve(config).toString(),
				"-data", workspace.toString());

			Process process = new ProcessBuilder(command)
				.directory(project)
				.redirectError(HOME.resolve("jdtls.log").toFile())
				.start();
			LspClient[] holder = new LspClient[1];
			holder[0] = new LspClient(process,
				(method, params) -> SwingUtilities.invokeLater(() -> onNotification(holder[0], method, params)),
				() -> SwingUtilities.invokeLater(() ->
				{
					if (client == holder[0])
					{
						ready = false;
						statusListener.accept("Language server stopped, see " + HOME.resolve("jdtls.log"));
					}
				}));
			client = holder[0];
			statusListener.accept("Starting Java language server...");
			initialize(holder[0], project);
		}
		catch (IOException e)
		{
			statusListener.accept("Autocomplete off: " + e.getMessage());
		}
	}

	void stop()
	{
		if (client != null)
		{
			LspClient old = client;
			client = null;
			old.close();
		}
		ready = false;
		imported = false;
		waiting.clear();
		versions.clear();
		diagnostics.clear();
		diagnosticListeners.forEach(Runnable::run);
	}

	private void initialize(LspClient started, File project)
	{
		Map<String, Object> completionItem = map(
			"snippetSupport", false,
			"resolveSupport", map("properties", new String[]{"additionalTextEdits", "documentation"}));
		Map<String, Object> capabilities = map(
			"workspace", map("configuration", true, "didChangeWatchedFiles", map("dynamicRegistration", true),
				// Renames come back as plain text edits; the IDE moves the file itself
				"workspaceEdit", map("documentChanges", false)),
			"textDocument", map(
				"synchronization", map("didSave", true),
				"completion", map("completionItem", completionItem, "contextSupport", true),
				"publishDiagnostics", map(),
				"semanticTokens", map(
					"dynamicRegistration", false,
					"requests", map("full", true),
					"formats", new String[]{"relative"},
					"tokenTypes", new String[]{"namespace", "class", "interface", "enum", "enumMember", "type",
						"typeParameter", "method", "property", "variable", "parameter", "modifier", "keyword",
						"annotation", "annotationMember", "record", "recordComponent"},
					"tokenModifiers", new String[]{"declaration", "static", "readonly", "deprecated", "abstract"})));
		Map<String, Object> params = map(
			"processId", ProcessHandle.current().pid(),
			"rootUri", project.toPath().toUri().toString(),
			"capabilities", capabilities,
			"initializationOptions", map(
				"extendedClientCapabilities", map("classFileContentsSupport", true),
				"settings", map("java", map("signatureHelp", map("enabled", true)))));

		started.request("initialize", params).whenComplete((result, error) -> SwingUtilities.invokeLater(() ->
		{
			if (client != started)
			{
				return;
			}
			if (error != null)
			{
				statusListener.accept("Language server failed to start: " + error.getMessage());
				return;
			}
			readLegend(result);
			started.notify("initialized", map());
			ready = true;
			statusListener.accept("Importing project...");
			waiting.forEach(this::sendOpen);
			waiting.clear();
		}));
	}

	/** The server says which numbers in its semantic tokens mean what */
	private void readLegend(JsonElement initializeResult)
	{
		tokenTypes.clear();
		tokenModifiers.clear();
		JsonObject capabilities = initializeResult.getAsJsonObject().getAsJsonObject("capabilities");
		if (capabilities.has("semanticTokensProvider"))
		{
			JsonObject legend = capabilities.getAsJsonObject("semanticTokensProvider").getAsJsonObject("legend");
			legend.getAsJsonArray("tokenTypes").forEach(t -> tokenTypes.add(t.getAsString()));
			legend.getAsJsonArray("tokenModifiers").forEach(t -> tokenModifiers.add(t.getAsString()));
		}
	}

	List<String> tokenTypes()
	{
		return tokenTypes;
	}

	List<String> tokenModifiers()
	{
		return tokenModifiers;
	}

	CompletableFuture<JsonElement> semanticTokens(String uri)
	{
		return request("textDocument/semanticTokens/full", map("textDocument", map("uri", uri)));
	}

	private void onNotification(LspClient from, String method, JsonObject params)
	{
		if (from != client)
		{
			return;
		}
		if (method.equals("textDocument/publishDiagnostics"))
		{
			Path path = toPath(params.get("uri").getAsString());
			if (path == null || !path.toString().endsWith(".java"))
			{
				return;
			}
			List<Diagnostic> list = new ArrayList<>();
			params.getAsJsonArray("diagnostics").forEach(d ->
			{
				Diagnostic diagnostic = new Diagnostic(d.getAsJsonObject());
				if (diagnostic.severity <= 2)
				{
					list.add(diagnostic);
				}
			});
			if (list.isEmpty())
			{
				diagnostics.remove(path);
			}
			else
			{
				diagnostics.put(path, list);
			}
			diagnosticListeners.forEach(Runnable::run);
		}
		else if (method.equals("language/status"))
		{
			String type = params.get("type").getAsString();
			if (type.equals("ServiceReady"))
			{
				imported = true;
				statusListener.accept("Java ready");
				// Names can be resolved properly now the project is imported
				diagnosticListeners.forEach(Runnable::run);
			}
			// Progress messages can arrive late, after the server has said it's ready
			else if (type.equals("Starting") && !imported)
			{
				statusListener.accept(params.get("message").getAsString());
			}
		}
	}

	void open(File file, String text)
	{
		if (ready)
		{
			sendOpen(key(file), text);
		}
		else if (client != null)
		{
			waiting.put(key(file), text);
		}
	}

	private void sendOpen(Path path, String text)
	{
		versions.put(path, 1);
		client.notify("textDocument/didOpen", map("textDocument",
			map("uri", path.toUri().toString(), "languageId", "java", "version", 1, "text", text)));
	}

	/** Sends the whole new text of an open document */
	void change(File file, String text)
	{
		Path path = key(file);
		if (waiting.containsKey(path))
		{
			waiting.put(path, text);
		}
		Integer version = versions.get(path);
		if (!ready || version == null)
		{
			return;
		}
		versions.put(path, version + 1);
		client.notify("textDocument/didChange", map(
			"textDocument", map("uri", path.toUri().toString(), "version", version + 1),
			"contentChanges", new Object[]{map("text", text)}));
	}

	void saved(File file)
	{
		if (ready && versions.containsKey(key(file)))
		{
			client.notify("textDocument/didSave", map("textDocument", map("uri", key(file).toUri().toString())));
		}
	}

	void close(File file)
	{
		Path path = key(file);
		waiting.remove(path);
		if (ready && versions.remove(path) != null)
		{
			client.notify("textDocument/didClose", map("textDocument", map("uri", path.toUri().toString())));
		}
	}

	/** Tells the server about changes made on disk. type is 1 created, 2 changed, 3 deleted. */
	void filesChanged(Map<Path, Integer> changes)
	{
		if (!ready || changes.isEmpty())
		{
			return;
		}
		List<Object> list = new ArrayList<>();
		changes.forEach((path, type) -> list.add(map("uri", path.toUri().toString(), "type", type)));
		client.notify("workspace/didChangeWatchedFiles", map("changes", list));
	}

	CompletableFuture<JsonElement> completion(File file, int line, int column)
	{
		return request("textDocument/completion", position(file, line, column));
	}

	CompletableFuture<JsonElement> resolve(JsonObject completionItem)
	{
		return request("completionItem/resolve", completionItem);
	}

	/** uri is a file or a library class */
	CompletableFuture<JsonElement> definition(String uri, int line, int column)
	{
		return request("textDocument/definition",
			map("textDocument", map("uri", uri), "position", map("line", line, "character", column)));
	}

	CompletableFuture<JsonElement> rename(File file, int line, int column, String newName)
	{
		Map<String, Object> params = position(file, line, column);
		params.put("newName", newName);
		return request("textDocument/rename", params);
	}

	CompletableFuture<JsonElement> classContents(String uri)
	{
		return request("java/classFileContents", map("uri", uri));
	}

	private CompletableFuture<JsonElement> request(String method, Object params)
	{
		return ready ? client.request(method, params) : CompletableFuture.completedFuture(JsonNull.INSTANCE);
	}

	private static Map<String, Object> position(File file, int line, int column)
	{
		return map("textDocument", map("uri", key(file).toUri().toString()),
			"position", map("line", line, "character", column));
	}

	/** Completion results are either a list or an object holding one */
	static JsonArray items(JsonElement result)
	{
		if (result.isJsonArray())
		{
			return result.getAsJsonArray();
		}
		return result.isJsonObject() ? result.getAsJsonObject().getAsJsonArray("items") : new JsonArray();
	}

	static Path key(File file)
	{
		return file.toPath().toAbsolutePath().normalize();
	}

	static Path toPath(String uri)
	{
		return uri.startsWith("file:") ? Paths.get(URI.create(uri)).normalize() : null;
	}

	static Map<String, Object> map(Object... pairs)
	{
		Map<String, Object> map = new LinkedHashMap<>();
		for (int i = 0; i < pairs.length; i += 2)
		{
			map.put((String) pairs[i], pairs[i + 1]);
		}
		return map;
	}

	/** The newest Java version any of the server's own bundles asks for, and at least 21 */
	static int requiredJava(Path server) throws IOException
	{
		int needed = 21;
		Pattern requirement = Pattern.compile("(?:osgi\\.ee=JavaSE\\)\\(version=|JavaSE-)(\\d+)");
		List<Path> bundles;
		try (Stream<Path> files = Files.list(server.resolve("plugins")))
		{
			bundles = files.filter(p -> p.getFileName().toString().startsWith("org.eclipse.core.filesystem_")
				|| p.getFileName().toString().startsWith("org.eclipse.jdt.ls.core_"))
				.collect(java.util.stream.Collectors.toList());
		}
		for (Path bundle : bundles)
		{
			try (java.util.jar.JarFile jar = new java.util.jar.JarFile(bundle.toFile()))
			{
				var attributes = jar.getManifest().getMainAttributes();
				Matcher m = requirement.matcher(attributes.getValue("Require-Capability") + " "
					+ attributes.getValue("Bundle-RequiredExecutionEnvironment"));
				while (m.find())
				{
					needed = Math.max(needed, Integer.parseInt(m.group(1)));
				}
			}
		}
		return needed;
	}

	private static String findJava(int needed) throws IOException
	{
		List<Path> homes = new ArrayList<>();
		homes.add(Paths.get(System.getProperty("java.home")));
		if (System.getenv("JAVA_HOME") != null)
		{
			homes.add(Paths.get(System.getenv("JAVA_HOME")));
		}
		for (String dir : new String[]{"C:\\Program Files\\Java", "C:\\Program Files\\Eclipse Adoptium",
			System.getProperty("user.home") + "\\.jdks", "/usr/lib/jvm"})
		{
			if (Files.isDirectory(Paths.get(dir)))
			{
				try (Stream<Path> children = Files.list(Paths.get(dir)))
				{
					children.forEach(homes::add);
				}
			}
		}
		Pattern version = Pattern.compile("JAVA_VERSION=\"(\\d+)");
		for (Path home : homes)
		{
			Path release = home.resolve("release");
			Path java = home.resolve("bin").resolve(
				System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java");
			if (Files.isRegularFile(release) && Files.isRegularFile(java))
			{
				Matcher m = version.matcher(Files.readString(release));
				if (m.find() && Integer.parseInt(m.group(1)) >= needed)
				{
					return java.toString();
				}
			}
		}
		return null;
	}

	/**
	 * The server needs Lombok as an agent to understand annotations such as @Getter. A newer server can need a
	 * newer Lombok than the project builds with, so ~/.rlpluginforge/lombok.jar is used first.
	 */
	private static File findLombok() throws IOException
	{
		File own = HOME.resolve("lombok.jar").toFile();
		if (own.isFile())
		{
			return own;
		}
		Path dir = Paths.get(System.getProperty("user.home"), ".gradle", "caches", "modules-2", "files-2.1",
			"org.projectlombok", "lombok");
		if (!Files.isDirectory(dir))
		{
			return null;
		}
		try (Stream<Path> files = Files.walk(dir))
		{
			return files.map(Path::toFile)
				.filter(f -> f.getName().endsWith(".jar") && !f.getName().endsWith("-sources.jar"))
				.max(java.util.Comparator.comparingLong(File::lastModified))
				.orElse(null);
		}
	}
}
