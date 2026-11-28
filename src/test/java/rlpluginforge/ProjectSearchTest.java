package rlpluginforge;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.assertEquals;

public class ProjectSearchTest
{
	@Rule
	public final TemporaryFolder folder = new TemporaryFolder();

	private Path write(String name, String content) throws IOException
	{
		Path path = folder.getRoot().toPath().resolve(name);
		Files.createDirectories(path.getParent());
		Files.writeString(path, content);
		return path.toAbsolutePath().normalize();
	}

	@Test
	public void searchesSourcesAndSkipsOutput() throws IOException
	{
		Path source = write("src/A.java", "one\r\n  Needle here\n");
		write("build/B.java", "needle");
		write(".git/c", "needle");
		write("binary", "needle\0");
		File root = folder.getRoot();

		List<ProjectSearch.Hit> hits = ProjectSearch.search(root, ProjectSearch.pattern("needle", false, false),
			Collections.emptyMap(), 10, () -> false);
		assertEquals(1, hits.size());
		assertEquals(source, hits.get(0).file);
		assertEquals(2, hits.get(0).line);
		assertEquals(2, hits.get(0).column);

		assertEquals(0, ProjectSearch.search(root, ProjectSearch.pattern("needle", true, false),
			Collections.emptyMap(), 10, () -> false).size());
		// What is on screen counts, not what was last saved
		assertEquals(1, ProjectSearch.search(root, ProjectSearch.pattern("fresh", false, false),
			Collections.singletonMap(source, "fresh"), 10, () -> false).size());
	}
}
