package rlpluginforge;

import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ProjectFilesTest
{
	@Rule
	public final TemporaryFolder folder = new TemporaryFolder();

	private interface Attempt
	{
		void run() throws IOException;
	}

	private static void assertRefused(Attempt attempt)
	{
		try
		{
			attempt.run();
		}
		catch (IOException expected)
		{
			return;
		}
		throw new AssertionError("Should have been refused");
	}

	@Test
	public void makesClassesInTheirPackageAndNeverOverwrites() throws IOException
	{
		File dir = folder.newFolder("src", "main", "java", "com", "example");
		File file = ProjectFiles.createJava(dir, "Thing", "class");
		assertEquals("package com.example;\n\npublic class Thing\n{\n}\n", Files.readString(file.toPath()));
		assertRefused(() -> ProjectFiles.createJava(dir, "Thing", "class"));
		assertRefused(() -> ProjectFiles.createJava(dir, "class", "class"));
		assertRefused(() -> ProjectFiles.createFolder(dir, "a..b", true));
		assertTrue(ProjectFiles.createFolder(dir, "a.b", true).isDirectory());
	}

	@Test
	public void checksNames()
	{
		assertNull(ProjectFiles.problemWith(".gitignore"));
		assertNotNull(ProjectFiles.problemWith("a/b"));
		assertNotNull(ProjectFiles.problemWith(".."));
		assertNotNull(ProjectFiles.problemWith("con.txt"));
		assertFalse(ProjectFiles.isClassName("1abc"));
	}

	@Test
	public void renamesAndPastesWithoutLosingFiles() throws IOException
	{
		File a = folder.newFile("a.txt");
		File b = folder.newFile("b.txt");
		assertRefused(() -> ProjectFiles.rename(a, "b.txt"));
		assertTrue(a.exists() && b.exists());
		assertEquals("A.txt", ProjectFiles.rename(a, "A.txt").getName());

		File dir = folder.newFolder("dir");
		new File(dir, "inner.txt").createNewFile();
		File copy = ProjectFiles.paste(dir, folder.getRoot(), false);
		assertEquals("dir2", copy.getName());
		assertTrue(new File(copy, "inner.txt").isFile());
		assertRefused(() -> ProjectFiles.paste(dir, dir, false));
		File moved = ProjectFiles.paste(b, dir, true);
		assertTrue(moved.isFile() && !b.exists());
	}

	@Test
	public void appliesEditsAcrossWindowsLineEndings()
	{
		String edits = "[{\"range\":{\"start\":{\"line\":0,\"character\":6},\"end\":{\"line\":0,\"character\":9}},"
			+ "\"newText\":\"New\"},{\"range\":{\"start\":{\"line\":1,\"character\":0},"
			+ "\"end\":{\"line\":1,\"character\":3}},\"newText\":\"Newer\"}]";
		assertEquals("class New {}\r\nNewer x;", ProjectFiles.applyEdits("class Old {}\r\nOld x;",
			new JsonParser().parse(edits).getAsJsonArray()));
	}
}
