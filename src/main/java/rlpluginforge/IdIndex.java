package rlpluginforge;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Index of the constants in net.runelite.api.gameval, read from the runelite-api sources jar. */
final class IdIndex
{
	static final class Entry
	{
		/** Top level class, eg ItemID */
		final String type;
		/** Name relative to the package, eg InterfaceID.Bankmain.ITEMS */
		final String reference;
		final int value;
		/** In-game name from the comment, or empty */
		final String label;
		private final String search;

		Entry(String type, String reference, int value, String label)
		{
			this.type = type;
			this.reference = reference;
			this.value = value;
			this.label = label;
			this.search = (reference + " " + label).toLowerCase(Locale.ROOT);
		}
	}

	private static final Pattern CLASS = Pattern.compile("\\bclass\\s+(\\w+)");
	private static final Pattern CONSTANT = Pattern.compile(
		"public static final int (\\w+)\\s*=\\s*(-?(?:0x[0-9a-fA-F_]+|\\d[\\d_]*))\\s*;");

	final List<Entry> entries;

	IdIndex(List<Entry> entries)
	{
		this.entries = entries;
	}

	/** Finds the most recently downloaded runelite-api sources in the Gradle cache. */
	static File findSourcesJar() throws IOException
	{
		String home = System.getenv("GRADLE_USER_HOME");
		Path gradle = home != null ? Paths.get(home) : Paths.get(System.getProperty("user.home"), ".gradle");
		Path dir = gradle.resolve("caches/modules-2/files-2.1/net.runelite/runelite-api");
		if (!Files.isDirectory(dir))
		{
			return null;
		}
		try (Stream<Path> files = Files.walk(dir))
		{
			return files.map(Path::toFile)
				.filter(f -> f.getName().endsWith("-sources.jar"))
				.max(Comparator.comparingLong(File::lastModified))
				.orElse(null);
		}
	}

	static IdIndex load(File sourcesJar) throws IOException
	{
		List<Entry> entries = new ArrayList<>();
		try (ZipFile zip = new ZipFile(sourcesJar))
		{
			Enumeration<? extends ZipEntry> all = zip.entries();
			while (all.hasMoreElements())
			{
				ZipEntry file = all.nextElement();
				if (file.getName().startsWith("net/runelite/api/gameval/") && file.getName().endsWith(".java"))
				{
					try (Reader in = new InputStreamReader(zip.getInputStream(file), StandardCharsets.UTF_8))
					{
						entries.addAll(parse(in));
					}
				}
			}
		}
		return new IdIndex(entries);
	}

	static List<Entry> parse(Reader source) throws IOException
	{
		List<Entry> entries = new ArrayList<>();
		Deque<String> classes = new ArrayDeque<>();
		String pending = null;
		String label = "";
		boolean inComment = false;
		BufferedReader in = new BufferedReader(source);
		String line;
		while ((line = in.readLine()) != null)
		{
			String text = line.trim();
			if (inComment)
			{
				if (text.contains("*/"))
				{
					inComment = false;
				}
				else if (text.startsWith("*") && label.isEmpty())
				{
					label = text.substring(1).trim();
				}
				continue;
			}
			if (text.startsWith("/*"))
			{
				inComment = !text.contains("*/");
				label = text.startsWith("/**") && !inComment
					? text.substring(3, text.length() - 2).trim() : "";
				continue;
			}

			Matcher constant = CONSTANT.matcher(text);
			if (constant.find())
			{
				if (!classes.isEmpty())
				{
					List<String> path = new ArrayList<>(classes);
					Collections.reverse(path);
					// ObjectID1 only holds the overflow of ObjectID, which extends it
					if (path.get(0).equals("ObjectID1"))
					{
						path.set(0, "ObjectID");
					}
					entries.add(new Entry(path.get(0), String.join(".", path) + "." + constant.group(1),
						parseInt(constant.group(2)), label));
				}
				label = "";
				continue;
			}

			Matcher type = CLASS.matcher(text);
			if (type.find())
			{
				pending = type.group(1);
			}
			if (text.contains("{") && pending != null)
			{
				classes.push(pending);
				pending = null;
			}
			if (text.startsWith("}") && !classes.isEmpty())
			{
				classes.pop();
			}
		}
		return entries;
	}

	private static int parseInt(String literal)
	{
		String s = literal.replace("_", "");
		boolean negative = s.startsWith("-");
		if (negative)
		{
			s = s.substring(1);
		}
		int value = s.startsWith("0x") ? Integer.parseUnsignedInt(s.substring(2), 16) : (int) Long.parseLong(s);
		return negative ? -value : value;
	}

	/**
	 * Every word of the query must appear in the name, or the query is the exact ID. Exact in-game
	 * names come first.
	 *
	 * @param type class to search, or null for all
	 */
	List<Entry> search(String query, String type, int limit)
	{
		String q = query.trim().toLowerCase(Locale.ROOT);
		if (q.isEmpty())
		{
			return Collections.emptyList();
		}
		Integer number = q.matches("-?\\d{1,9}") ? Integer.valueOf(q) : null;
		String[] words = q.split("\\s+");
		List<Entry> exact = new ArrayList<>();
		List<Entry> partial = new ArrayList<>();
		for (Entry e : entries)
		{
			if (type != null && !type.equals(e.type))
			{
				continue;
			}
			if (number != null)
			{
				if (e.value == number)
				{
					exact.add(e);
				}
			}
			else if (e.label.equalsIgnoreCase(q))
			{
				exact.add(e);
			}
			else if (matches(e.search, words))
			{
				partial.add(e);
			}
		}
		exact.addAll(partial);
		return exact.size() > limit ? new ArrayList<>(exact.subList(0, limit)) : exact;
	}

	private static boolean matches(String text, String[] words)
	{
		for (String word : words)
		{
			if (!text.contains(word))
			{
				return false;
			}
		}
		return true;
	}
}
