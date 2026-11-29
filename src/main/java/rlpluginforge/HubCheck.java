package rlpluginforge;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * Looks for things which get a plugin turned down by the Plugin Hub. It reads text, it doesn't understand the
 * code, so passing doesn't mean a plugin will be accepted. The reviewers decide that.
 * <p>
 * The rules were taken from the pages below on {@link #CHECKED}. They change, so update this class when they do.
 */
final class HubCheck
{
	static final String CHECKED = "29 November 2026";
	static final String HUB = "https://github.com/runelite/plugin-hub";
	static final String REJECTED = "https://github.com/runelite/runelite/wiki/Rejected-or-Rolled-Back-Features";
	static final String JAGEX = "https://secure.runescape.com/m=news/third-party-client-guidelines?oldschool=1";

	enum Level
	{
		/** Breaks a written rule: the plugin can't be prepared for submission */
		BLOCKER,
		/** Might break a rule, a person has to decide */
		WARNING,
		/** Worth knowing */
		NOTE
	}

	static final class Finding
	{
		final Level level;
		final String title;
		final String detail;
		/** Where it is, or null if it's about the project as a whole */
		final File file;
		final int line;
		final String source;

		Finding(Level level, String title, String detail, File file, int line, String source)
		{
			this.level = level;
			this.title = title;
			this.detail = detail;
			this.file = file;
			this.line = line;
			this.source = source;
		}

		@Override
		public String toString()
		{
			return level + ": " + title + (file == null ? "" : " (" + file.getName() + ":" + line + ")") + ". " + detail;
		}
	}

	private static final class Rule
	{
		final Level level;
		final Pattern pattern;
		final String title;
		final String detail;
		final String source;

		Rule(Level level, String regex, String title, String detail, String source)
		{
			this.level = level;
			this.pattern = Pattern.compile(regex);
			this.title = title;
			this.detail = detail;
			this.source = source;
		}
	}

	private static Rule blocker(String regex, String title, String detail)
	{
		return new Rule(Level.BLOCKER, regex, title, detail, REJECTED);
	}

	private static Rule warning(String regex, String title, String detail, String source)
	{
		return new Rule(Level.WARNING, regex, title, detail, source);
	}

	/** Run against code with comments and the insides of strings removed */
	private static final List<Rule> CODE = Arrays.asList(
		blocker("java\\.lang\\.reflect|\\bsetAccessible\\s*\\(|\\bgetDeclared(Field|Method|Constructor)s?\\s*\\(|\\bClass\\.forName\\s*\\(",
			"Reflection", "Java reflection isn't allowed."),
		blocker("com\\.sun\\.jna|\\bSystem\\.(load|loadLibrary)\\s*\\(|\\bnative\\s+[\\w<>\\[\\]]+\\s+\\w+\\s*\\(",
			"Native code", "JNI and JNA aren't allowed."),
		blocker("\\bProcessBuilder\\b|\\bRuntime\\.getRuntime\\b|java\\.lang\\.Runtime\\b",
			"Runs programs", "Starting external programs and using java.lang.Runtime aren't allowed."),
		blocker("\\bURLClassLoader\\b|\\bdefineClass\\s*\\(|\\bextends\\s+ClassLoader\\b|\\bScriptEngine(Manager)?\\b",
			"Loads code while running", "All of a plugin's code has to be in what is reviewed."),
		blocker("\\bThread\\.sleep\\s*\\(", "Thread.sleep", "Not allowed. Schedule the work instead."),
		warning("\\.interrupt\\s*\\(\\s*\\)", "Thread interrupt", "Thread.interrupt isn't allowed.", REJECTED),
		blocker("\\bDesktop\\.getDesktop\\b|\\bLinkBrowser\\.open\\s*\\(", "Opens files or programs",
			"Desktop and LinkBrowser.open aren't allowed. LinkBrowser.browse is."),
		blocker("\\bjava\\.awt\\.Robot\\b|\\bnew\\s+Robot\\s*\\(", "java.awt.Robot", "Generating input isn't allowed."),
		blocker("\\bKeyboardFocusManager\\b", "KeyboardFocusManager", "Not allowed."),
		blocker("java\\.lang\\.management", "java.lang.management", "Not allowed."),
		blocker("\\bHttpURLConnection\\b|java\\.net\\.http\\b|\\.openConnection\\s*\\(|\\bnew\\s+URL\\s*\\([^;]*\\.openStream\\s*\\(|\\bnew\\s+(Server)?Socket\\s*\\(",
			"Network client other than OkHttp", "Use the OkHttpClient which RuneLite injects."),
		blocker("\\bHttpServer\\b|\\bServerSocket\\b", "Listens for connections",
			"Plugins which expose player information over HTTP are rejected."),
		blocker("\\bnew\\s+Gson(Builder)?\\s*\\(", "Own Gson instance",
			"Inject RuneLite's Gson, and use newBuilder() to change it."),
		blocker("\\bnew\\s+OkHttpClient\\b", "Own OkHttpClient", "Inject RuneLite's OkHttpClient."),
		blocker("\\bnew\\s+(java\\.io\\.)?(File|FileInputStream|FileOutputStream|FileReader|FileWriter|RandomAccessFile)\\s*\\("
				+ "|\\bimport\\s+java\\.io\\.File\\s*;|\\bimport\\s+java\\.nio\\.file\\.Files\\s*;|\\bjava\\.nio\\.file\\.Files\\.",
			"java.io file access", "Use RuneLite's Filepath for files."),
		warning("\\bFilepath\\.Unchecked\\b", "Filepath.Unchecked", "Restricted: needs a manual review.", REJECTED),
		warning("\\bhopToWorld\\s*\\(", "World hopping", "Client.hopToWorld is restricted.", REJECTED),
		warning("\\bsetCanSendPackets\\s*\\(", "Scripts which send packets", "setCanSendPackets is restricted.", REJECTED),
		warning("\\brunScript\\s*\\(", "Runs client scripts",
			"Client.runScript gets extra review, and scripts may not send actions to the server.", REJECTED),
		warning("\\b(createMenuEntry|addMenuEntry)\\s*\\(", "Adds menu entries",
			"New entries which send an action to the server aren't allowed.", JAGEX),
		warning("\\bsetMenuEntries\\s*\\(", "Changes the menu",
			"Conditionally removing entries isn't allowed, nor is changing PvP options.", REJECTED),
		warning("\\bCHATBOX_TYPED_TEXT\\b|\\bINPUT_TEXT\\b|\\bChatInput\\b|\\bChatboxInput\\b", "Chat input",
			"Putting text in the chatbox or changing a message being sent counts as autotyping.", REJECTED),
		warning("\\bnew\\s+(KeyEvent|MouseEvent)\\s*\\(|\\bdispatchEvent\\s*\\(", "Generates input events",
			"Creating key or mouse input looks like a macro.", REJECTED),
		warning("\\bsetHidden\\s*\\(\\s*false", "Unhides interface", "Unhiding interface components isn't allowed.", JAGEX),
		new Rule(Level.NOTE, "\\bsetHidden\\s*\\((?!\\s*(true|false)\\b)", "Shows or hides interface",
			"Hiding is usually fine, as is restoring what your plugin hid. Unhiding what the game hid isn't.", JAGEX),
		warning("\\bsetOriginal(X|Y|Width|Height)\\s*\\(", "Moves or resizes interface",
			"Click zones for combat, inventory, equipment, spells and prayers may not be moved or resized.", JAGEX),
		warning("\\bsetCamera(Yaw|Pitch)Target\\s*\\(", "Moves the camera", "Camera presets are rejected.", REJECTED),
		warning("\\b(setPluginEnabled|startPlugin|stopPlugin)\\s*\\(", "Controls other plugins",
			"Plugins may not change other plugins or their settings.", REJECTED),
		warning("\\bgetPassword\\s*\\(|\\bsetPassword\\s*\\(", "Handles passwords",
			"Storing account credentials is rejected.", REJECTED),
		new Rule(Level.NOTE, "\\bOkHttpClient\\b", "Uses the network", "Network code gets extra review.", REJECTED)
	);

	/** Ideas which have been turned down, matched against the plugin's description and class names */
	private static final String[][] IDEAS = {
		{"zulrah|inferno|\\bjad\\b|fight ?cave|cerberus|demonic ?gorilla|volcanic ?mine|sotetseg", "Helpers for these fights"},
		{"\\baoe\\b|projectile|impact (tile|location)", "Showing where attacks will land"},
		{"prayer (flick|switch|helper|indicator)|what to pray", "Indicating which prayer to use"},
		{"barbarian ?assault.*call|sepulchre.*trap", "This assistance"},
		{"freeze ?timer|skull warning|\\bpk(er|ing)? (warning|helper)|attackable players", "PvP advantages"},
		{"puro.?puro|afk agility", "This training aid"},
		{"auto.?typ|text expan|paste (into|to) chat|mouse ?keys|controller support|touch ?screen", "Input assistance"},
		{"bttv|7tv|ffz|twitch emote", "Third party emotes"},
		{"credential|password manager|account switcher", "Storing account credentials"},
		{"crowd.?sourc", "Collecting data about other players"},
		{"\\bnsfw\\b|\\badult\\b", "Adult content"},
	};

	/** Libraries which come with the client, so need no verification */
	private static final String[] PROVIDED = {"net.runelite", "com.google.guava", "com.google.inject",
		"com.google.code.gson", "com.squareup.okhttp3", "org.projectlombok"};

	private final File project;
	private final List<Finding> findings = new ArrayList<>();
	private final Properties properties = new Properties();

	private HubCheck(File project)
	{
		this.project = project;
	}

	/** Blockers first. Reads the files as saved on disk. */
	static List<Finding> check(File project) throws IOException
	{
		HubCheck check = new HubCheck(project);
		check.properties();
		check.repository();
		check.build();
		check.sources();
		check.findings.sort(Comparator.comparing((Finding f) -> f.level));
		return check.findings;
	}

	/** The plugin's runelite-plugin.properties, empty if there isn't one */
	static Properties properties(File project)
	{
		Properties result = new Properties();
		try (Reader reader = Files.newBufferedReader(new File(project, "runelite-plugin.properties").toPath()))
		{
			result.load(reader);
		}
		catch (IOException | IllegalArgumentException e)
		{
			result.clear();
		}
		return result;
	}

	private void add(Level level, String title, String detail, File file, int line, String source)
	{
		findings.add(new Finding(level, title, detail, file, line, source));
	}

	private void properties()
	{
		File file = new File(project, "runelite-plugin.properties");
		if (!file.isFile())
		{
			add(Level.BLOCKER, "No runelite-plugin.properties", "The Plugin Hub reads the plugin's details from it.",
				null, 0, HUB);
			return;
		}
		properties.putAll(properties(project));
		for (String key : new String[]{"displayName", "author", "description", "tags", "plugins"})
		{
			if (properties.getProperty(key, "").trim().isEmpty())
			{
				add(Level.BLOCKER, "Missing " + key, "Add " + key + "= to runelite-plugin.properties.", file, 1, HUB);
			}
		}
		for (String name : properties.getProperty("plugins", "").split(","))
		{
			String path = "src/main/java/" + name.trim().replace('.', '/') + ".java";
			if (!name.trim().isEmpty() && !new File(project, path).isFile())
			{
				add(Level.BLOCKER, "Plugin class not found", "plugins= names " + name.trim() + " but there is no "
					+ path + ".", file, 1, HUB);
			}
		}
		String build = properties.getProperty("build", "").trim();
		if (!build.equals("standard") && !build.equals("gradle"))
		{
			add(Level.WARNING, "Build type not set", "Add build=standard, unless the plugin needs its own build steps.",
				file, 1, HUB);
		}
		String about = properties.getProperty("displayName", "") + " " + properties.getProperty("description", "")
			+ " " + properties.getProperty("tags", "");
		ideas(about, file);
	}

	private void ideas(String text, File file)
	{
		for (String[] idea : IDEAS)
		{
			Matcher match = Pattern.compile(idea[0], Pattern.CASE_INSENSITIVE).matcher(text);
			if (match.find())
			{
				add(Level.WARNING, "Mentions \"" + match.group() + "\"", idea[1]
					+ " has been rejected or is against Jagex's rules. Check yours is different.", file, 1, REJECTED);
			}
		}
	}

	private void repository() throws IOException
	{
		if (!new File(project, "LICENSE").isFile() && !new File(project, "LICENSE.txt").isFile()
			&& !new File(project, "LICENSE.md").isFile())
		{
			add(Level.WARNING, "No LICENSE file", "The Plugin Hub instructions ask for the BSD 2-Clause licence.",
				null, 0, HUB);
		}
		File icon = new File(project, "icon.png");
		if (icon.isFile())
		{
			BufferedImage image = ImageIO.read(icon);
			if (image == null)
			{
				add(Level.BLOCKER, "icon.png isn't an image", "It has to be a PNG no larger than 48x72.", icon, 1, HUB);
			}
			else if (image.getWidth() > 48 || image.getHeight() > 72)
			{
				add(Level.BLOCKER, "icon.png is too large", "It is " + image.getWidth() + "x" + image.getHeight()
					+ ", the limit is 48x72.", icon, 1, HUB);
			}
		}
		else
		{
			add(Level.NOTE, "No icon.png", "Optional: up to 48x72, in the project's top folder.", null, 0, HUB);
		}
		Files.walkFileTree(project.toPath(), new SimpleFileVisitor<Path>()
		{
			@Override
			public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes)
			{
				String name = dir.equals(project.toPath()) ? "" : dir.getFileName().toString();
				return name.equals("build") && dir.getParent().equals(project.toPath())
					|| name.equals("out") || name.equals("bin") || name.startsWith(".")
					? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFile(Path path, BasicFileAttributes attributes)
			{
				String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
				if ((name.endsWith(".jar") || name.endsWith(".class") || name.endsWith(".dll") || name.endsWith(".so"))
					&& !name.equals("gradle-wrapper.jar"))
				{
					add(Level.BLOCKER, "Compiled file in the project", "Everything has to be reviewable source: "
						+ project.toPath().relativize(path), path.toFile(), 1, REJECTED);
				}
				else if (name.endsWith(".kt") || name.endsWith(".scala") || name.endsWith(".groovy"))
				{
					add(Level.BLOCKER, "Not Java", "Plugins must be written in Java.", path.toFile(), 1, REJECTED);
				}
				return FileVisitResult.CONTINUE;
			}
		});
	}

	private void build() throws IOException
	{
		File file = new File(project, "build.gradle");
		if (!file.isFile())
		{
			add(Level.BLOCKER, "No build.gradle", "Start from RuneLite's example plugin.", null, 0, HUB);
			return;
		}
		String text = strip(read(file), true);
		if (!text.contains("latest.release"))
		{
			add(Level.WARNING, "Client version is pinned", "Use runeLiteVersion = 'latest.release'.", file, 1, HUB);
		}
		boolean standard = "standard".equals(properties.getProperty("build", "").trim());
		Matcher dependency = Pattern.compile("(?m)^\\s*(implementation|compile|api|runtimeOnly)\\b[ (]+(.+)$")
			.matcher(text);
		while (dependency.find())
		{
			String what = dependency.group(2).trim();
			if (Arrays.stream(PROVIDED).noneMatch(what::contains))
			{
				add(standard ? Level.BLOCKER : Level.WARNING, "Extra dependency", (standard
					? "build=standard replaces build.gradle, so this would be missing. Use build=gradle and add "
					: "Needs ") + "verification metadata, which a maintainer checks by hand: " + what,
					file, lineAt(text, dependency.start(2)), HUB);
			}
		}
	}

	private void sources() throws IOException
	{
		Path root = project.toPath().resolve("src/main/java");
		if (!Files.isDirectory(root))
		{
			add(Level.BLOCKER, "No src/main/java", "The plugin's code belongs there.", null, 0, HUB);
			return;
		}
		List<Path> files = new ArrayList<>();
		try (java.util.stream.Stream<Path> walk = Files.walk(root))
		{
			walk.filter(p -> p.toString().endsWith(".java")).sorted().forEach(files::add);
		}
		StringBuilder names = new StringBuilder();
		Map<String, Finding> combined = new LinkedHashMap<>();
		boolean overlay = false;
		for (Path path : files)
		{
			File file = path.toFile();
			String source = read(file);
			String code = strip(source, false);
			names.append(file.getName().replace(".java", "").replaceAll("(?<=[a-z])(?=[A-Z])", " ")).append('\n');
			if (Pattern.compile("(?m)^\\s*package\\s+net\\.runelite\\b").matcher(code).find())
			{
				add(Level.BLOCKER, "net.runelite package", "Use a package of your own.", file, 1, REJECTED);
			}
			for (Rule rule : CODE)
			{
				Matcher match = rule.pattern.matcher(code);
				// One of each per file is enough to find them all
				if (match.find())
				{
					add(rule.level, rule.title, rule.detail, file, lineAt(code, match.start()), rule.source);
				}
			}
			menuActions(file, source, code);
			overlay |= Pattern.compile("\\bextends\\s+Overlay(Panel)?\\b").matcher(code).find();
			remember(combined, "projectile", "\\b(ProjectileMoved|getProjectiles)\\b", file, code,
				"Reads projectiles", "Showing projectile targets or where they will land isn't allowed.");
			remember(combined, "prayer", "\\bPrayer\\.PROTECT_FROM_\\w+", file, code,
				"Uses protection prayers", "Indicating which prayer to use isn't allowed.");
			remember(combined, "ids", "(?i)String\\s+\\w*(npc|animation|graphic|projectile|object)\\w*ids\\w*\\s*\\(",
				file, code, "Settings taking game IDs",
				"Plugins driven by IDs which the user types in are rejected.");
		}
		if (!overlay)
		{
			// Reading these is only a problem when something is drawn from it
			combined.remove("projectile");
			combined.remove("prayer");
		}
		findings.addAll(combined.values());
		ideas(names.toString(), root.toFile());
	}

	private static void remember(Map<String, Finding> found, String key, String regex, File file, String code,
		String title, String detail)
	{
		Matcher match = Pattern.compile(regex).matcher(code);
		if (!found.containsKey(key) && match.find())
		{
			found.put(key, new Finding(Level.WARNING, title, detail, file, lineAt(code, match.start()),
				key.equals("ids") ? REJECTED : JAGEX));
		}
	}

	/** menuAction is forbidden apart from one call which fetches the collection log */
	private void menuActions(File file, String source, String code)
	{
		Matcher match = Pattern.compile("\\bmenuAction\\s*\\(").matcher(code);
		while (match.find())
		{
			// Skips a plugin's own method of that name
			if (Pattern.compile("\\b(void|boolean|int|String)\\s+$").matcher(code.substring(0, match.start())).find())
			{
				continue;
			}
			int end = code.indexOf(';', match.start());
			String call = source.substring(match.start(), end < 0 ? source.length() : end);
			boolean collectionLog = call.contains("Collection.SEARCH_TOGGLE");
			add(collectionLog ? Level.WARNING : Level.BLOCKER, "Client.menuAction", collectionLog
				? "This looks like the one accepted use, fetching the collection log. A reviewer will check it."
				: "Sending game actions from code isn't allowed.", file, lineAt(code, match.start()), REJECTED);
		}
	}

	private static String read(File file) throws IOException
	{
		// Not readString: a stray byte which isn't UTF-8 shouldn't stop the check
		return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
	}

	private static int lineAt(String text, int offset)
	{
		int line = 1;
		for (int i = 0; i < offset; i++)
		{
			if (text.charAt(i) == '\n')
			{
				line++;
			}
		}
		return line;
	}

	/**
	 * Blanks out comments, and the insides of strings unless they are to be kept. Everything stays at the same
	 * offset, so positions found in the result are positions in the source.
	 */
	static String strip(String source, boolean keepStrings)
	{
		char[] out = source.toCharArray();
		int n = out.length;
		int i = 0;
		while (i < n)
		{
			char c = source.charAt(i);
			if (source.startsWith("//", i))
			{
				while (i < n && source.charAt(i) != '\n')
				{
					out[i++] = ' ';
				}
			}
			else if (source.startsWith("/*", i))
			{
				int end = source.indexOf("*/", i + 2);
				end = end < 0 ? n : end + 2;
				for (; i < end; i++)
				{
					out[i] = source.charAt(i) == '\n' ? '\n' : ' ';
				}
			}
			else if (c == '"' || c == '\'')
			{
				String quote = source.startsWith("\"\"\"", i) ? "\"\"\"" : String.valueOf(c);
				i += quote.length();
				while (i < n && !source.startsWith(quote, i) && (quote.length() == 3 || source.charAt(i) != '\n'))
				{
					int length = source.charAt(i) == '\\' ? 2 : 1;
					for (int j = 0; j < length && i < n; j++, i++)
					{
						if (!keepStrings && source.charAt(i) != '\n')
						{
							out[i] = ' ';
						}
					}
				}
				i += quote.length();
			}
			else
			{
				i++;
			}
		}
		return new String(out);
	}
}
