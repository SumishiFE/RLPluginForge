package rlpluginforge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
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
import java.util.Comparator;
import java.util.List;
import javax.lang.model.SourceVersion;

/** What can be done to the files of a project. Nothing here ever overwrites an existing file. */
final class ProjectFiles
{
	/** @return why the name can't be used for a file or folder, or null if it can */
	static String problemWith(String name)
	{
		if (name == null || name.trim().isEmpty() || name.equals(".") || name.equals(".."))
		{
			return "Enter a name.";
		}
		if (name.matches(".*[\\\\/:*?\"<>|\\x00-\\x1f].*") || name.endsWith(".") || name.endsWith(" "))
		{
			return "Names can't contain \\ / : * ? \" < > | or end with a dot or space.";
		}
		if (name.matches("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?"))
		{
			return "Windows reserves that name.";
		}
		return null;
	}

	static boolean isClassName(String name)
	{
		return SourceVersion.isIdentifier(name) && !SourceVersion.isKeyword(name);
	}

	/** The package a Java file in this folder belongs to, empty if none */
	static String packageOf(File folder)
	{
		List<String> parts = new ArrayList<>();
		for (File f = folder; f != null; f = f.getParentFile())
		{
			// The source root, eg src/main/java
			File parent = f.getParentFile();
			if (f.getName().equals("java") && parent != null && parent.getParentFile() != null
				&& parent.getParentFile().getName().equals("src"))
			{
				return String.join(".", parts);
			}
			parts.add(0, f.getName());
		}
		return "";
	}

	/** @param kind class, interface or enum */
	static File createJava(File folder, String name, String kind) throws IOException
	{
		if (!isClassName(name))
		{
			throw new IOException("\"" + name + "\" isn't a valid Java name.");
		}
		String packageName = packageOf(folder);
		String header = packageName.isEmpty() ? "" : "package " + packageName + ";\n\n";
		File file = new File(folder, name + ".java");
		create(file, header + "public " + kind + " " + name + "\n{\n}\n");
		return file;
	}

	static void create(File file, String content) throws IOException
	{
		if (file.exists())
		{
			throw new IOException(file.getName() + " already exists.");
		}
		Files.createDirectories(file.getParentFile().toPath());
		Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8), java.nio.file.StandardOpenOption.CREATE_NEW);
	}

	/** Creates a folder, or several for a dotted package name inside the Java sources */
	static File createFolder(File parent, String name, boolean asPackage) throws IOException
	{
		File folder = parent;
		for (String part : asPackage ? name.split("\\.", -1) : new String[]{name})
		{
			String problem = problemWith(part);
			if (problem != null)
			{
				throw new IOException(problem);
			}
			folder = new File(folder, part);
		}
		if (folder.exists())
		{
			throw new IOException(name + " already exists.");
		}
		Files.createDirectories(folder.toPath());
		return folder;
	}

	static File rename(File file, String name) throws IOException
	{
		String problem = problemWith(name);
		if (problem != null)
		{
			throw new IOException(problem);
		}
		File target = new File(file.getParentFile(), name);
		if (target.exists())
		{
			// Changing only the capitals of a name goes through a temporary one on Windows
			if (!name.equalsIgnoreCase(file.getName()) || !Files.isSameFile(file.toPath(), target.toPath()))
			{
				throw new IOException(name + " already exists.");
			}
			File temporary = new File(file.getParentFile(), name + ".renaming" + System.nanoTime());
			Files.move(file.toPath(), temporary.toPath());
			Files.move(temporary.toPath(), target.toPath());
			return target;
		}
		Files.move(file.toPath(), target.toPath());
		return target;
	}

	/** Copies or moves a file or folder into another, adding a number to the name if it's taken */
	static File paste(File source, File folder, boolean move) throws IOException
	{
		Path from = source.toPath().toAbsolutePath().normalize();
		Path into = folder.toPath().toAbsolutePath().normalize();
		if (!Files.exists(from))
		{
			throw new IOException(source.getName() + " no longer exists.");
		}
		if (Files.isDirectory(from) && into.startsWith(from))
		{
			throw new IOException("A folder can't be put inside itself.");
		}
		if (move && into.equals(from.getParent()))
		{
			return source;
		}
		Path target = into.resolve(source.getName());
		String name = source.getName();
		int dot = source.isFile() ? name.lastIndexOf('.') : -1;
		for (int i = 2; Files.exists(target); i++)
		{
			target = into.resolve(dot > 0 ? name.substring(0, dot) + i + name.substring(dot) : name + i);
		}
		if (move)
		{
			Files.move(from, target);
		}
		else
		{
			copy(from, target);
		}
		return target.toFile();
	}

	private static void copy(Path from, Path to) throws IOException
	{
		Files.walkFileTree(from, new SimpleFileVisitor<Path>()
		{
			@Override
			public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) throws IOException
			{
				Files.createDirectory(to.resolve(from.relativize(dir).toString()));
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException
			{
				Files.copy(file, from.equals(file) ? to : to.resolve(from.relativize(file).toString()));
				return FileVisitResult.CONTINUE;
			}
		});
	}

	/** Only used when there's no recycle bin. Links are removed, not followed. */
	static void deletePermanently(File file) throws IOException
	{
		try (java.util.stream.Stream<Path> all = Files.walk(file.toPath()))
		{
			for (Path path : (Iterable<Path>) all.sorted(Comparator.reverseOrder())::iterator)
			{
				Files.delete(path);
			}
		}
	}

	/** Applies a language server's text edits, which are given by line and character */
	static String applyEdits(String text, JsonArray edits)
	{
		List<Integer> lines = new ArrayList<>(Arrays.asList(0));
		for (int i = 0; i < text.length(); i++)
		{
			if (text.charAt(i) == '\n')
			{
				lines.add(i + 1);
			}
		}
		List<int[]> ranges = new ArrayList<>();
		List<String> replacements = new ArrayList<>();
		edits.forEach(e ->
		{
			JsonObject range = e.getAsJsonObject().getAsJsonObject("range");
			JsonObject start = range.getAsJsonObject("start");
			JsonObject end = range.getAsJsonObject("end");
			ranges.add(new int[]{
				lines.get(start.get("line").getAsInt()) + start.get("character").getAsInt(),
				lines.get(end.get("line").getAsInt()) + end.get("character").getAsInt(),
				ranges.size()});
			replacements.add(e.getAsJsonObject().get("newText").getAsString());
		});
		// From the end, so earlier positions stay valid
		ranges.sort(Comparator.<int[]>comparingInt(r -> r[0]).reversed());
		StringBuilder result = new StringBuilder(text);
		ranges.forEach(r -> result.replace(r[0], r[1], replacements.get(r[2])));
		return result.toString();
	}
}
