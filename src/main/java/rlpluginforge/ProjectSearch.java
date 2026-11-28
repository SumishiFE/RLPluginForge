package rlpluginforge;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Text search over the files of a project. */
final class ProjectSearch
{
	static final class Hit
	{
		final Path file;
		/** From 1 */
		final int line;
		final int column;
		final int length;
		final String text;

		Hit(Path file, int line, int column, int length, String text)
		{
			this.file = file;
			this.line = line;
			this.column = column;
			this.length = length;
			this.text = text;
		}
	}

	private static final long MAX_FILE = 1_000_000;
	/** Build output and tool folders, skipped at any depth when they start with a dot, else only at the top */
	private static final List<String> OUTPUT = Arrays.asList("build", "bin", "out", "target");

	static Pattern pattern(String query, boolean matchCase, boolean regex)
	{
		return Pattern.compile(regex ? query : Pattern.quote(query),
			matchCase ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	}

	/**
	 * One hit per matching line.
	 *
	 * @param unsaved text of files being edited, used instead of what's on disk
	 */
	static List<Hit> search(File project, Pattern pattern, Map<Path, String> unsaved, int limit,
		BooleanSupplier cancelled) throws IOException
	{
		Path root = project.toPath().toAbsolutePath().normalize();
		List<Path> files = new ArrayList<>();
		Files.walkFileTree(root, new SimpleFileVisitor<Path>()
		{
			@Override
			public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes)
			{
				if (cancelled.getAsBoolean())
				{
					return FileVisitResult.TERMINATE;
				}
				if (dir.equals(root))
				{
					return FileVisitResult.CONTINUE;
				}
				String name = dir.getFileName().toString();
				boolean skip = name.startsWith(".") || dir.getParent().equals(root) && OUTPUT.contains(name);
				return skip ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
			{
				if (attributes.isRegularFile() && attributes.size() <= MAX_FILE)
				{
					files.add(file);
				}
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFileFailed(Path file, IOException e)
			{
				return FileVisitResult.CONTINUE;
			}
		});
		Collections.sort(files);

		List<Hit> hits = new ArrayList<>();
		for (Path file : files)
		{
			if (cancelled.getAsBoolean())
			{
				break;
			}
			String content = unsaved.get(file);
			if (content == null)
			{
				try
				{
					content = Files.readString(file, StandardCharsets.UTF_8);
				}
				catch (IOException e)
				{
					// Not text
					continue;
				}
			}
			if (content.indexOf('\0') >= 0)
			{
				continue;
			}
			String[] lines = content.split("\r?\n");
			for (int i = 0; i < lines.length; i++)
			{
				Matcher m = pattern.matcher(lines[i]);
				if (m.find() && m.end() > m.start())
				{
					hits.add(new Hit(file, i + 1, m.start(), m.end() - m.start(), lines[i].trim()));
					if (hits.size() >= limit)
					{
						return hits;
					}
				}
			}
		}
		return hits;
	}
}
