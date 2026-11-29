package rlpluginforge;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class HubCheckTest
{
	@Rule
	public final TemporaryFolder folder = new TemporaryFolder();

	private File write(String path, String content) throws IOException
	{
		File file = new File(folder.getRoot(), path);
		file.getParentFile().mkdirs();
		Files.writeString(file.toPath(), content);
		return file;
	}

	private void plugin(String body) throws IOException
	{
		write("runelite-plugin.properties", "displayName=Thing\nauthor=a\ndescription=Shows a thing\ntags=thing\n"
			+ "plugins=com.example.ThingPlugin\nbuild=standard\n");
		write("build.gradle", "def runeLiteVersion = 'latest.release'\ndependencies {\n"
			+ "\tcompileOnly 'net.runelite:client:latest.release'\n"
			+ "\ttestImplementation 'junit:junit:4.12'\n}\n");
		write("LICENSE", "BSD");
		write("src/main/java/com/example/ThingPlugin.java", "package com.example;\n\nclass ThingPlugin\n{\n" + body
			+ "\n}\n");
	}

	private List<String> titles(HubCheck.Level level) throws IOException
	{
		return HubCheck.check(folder.getRoot()).stream().filter(f -> f.level == level).map(f -> f.title)
			.collect(Collectors.toList());
	}

	@Test
	public void passesAPlainPlugin() throws IOException
	{
		plugin("\t// Thread.sleep(1) in a comment\n\tString s = \"new Gson() in a string\";\n\tchar quote = '\"';");
		assertEquals("[]", titles(HubCheck.Level.BLOCKER).toString());
		assertEquals("[]", titles(HubCheck.Level.WARNING).toString());
	}

	@Test
	public void blocksForbiddenCodeAndSaysWhere() throws IOException
	{
		plugin("\tvoid a() throws Exception\n\t{\n\t\tThread.sleep(1);\n\t\tnew ProcessBuilder(\"x\");\n"
			+ "\t\tgetClass().getDeclaredField(\"x\").setAccessible(true);\n\t}");
		assertEquals("[Reflection, Runs programs, Thread.sleep]",
			titles(HubCheck.Level.BLOCKER).stream().sorted().collect(Collectors.toList()).toString());
		HubCheck.Finding sleep = HubCheck.check(folder.getRoot()).stream()
			.filter(f -> f.title.equals("Thread.sleep")).findFirst().get();
		assertEquals(7, sleep.line);
	}

	@Test
	public void allowsOnlyTheCollectionLogMenuAction() throws IOException
	{
		plugin("\tvoid a()\n\t{\n\t\tclient.menuAction(-1, InterfaceID.Collection.SEARCH_TOGGLE, CC_OP, 1, -1, "
			+ "\"Search\", null);\n\t}");
		assertTrue(titles(HubCheck.Level.BLOCKER).isEmpty());
		assertTrue(titles(HubCheck.Level.WARNING).contains("Client.menuAction"));
		plugin("\tvoid a()\n\t{\n\t\tclient.menuAction(0, 0, CC_OP, 1, -1, \"Drop\", null);\n\t}");
		assertTrue(titles(HubCheck.Level.BLOCKER).contains("Client.menuAction"));
	}

	@Test
	public void checksTheProjectItself() throws IOException
	{
		plugin("");
		write("build.gradle", "def runeLiteVersion = 'latest.release'\ndependencies {\n"
			+ "\timplementation 'org.example:library:1.0'\n}\n");
		write("lib/thing.jar", "x");
		write("runelite-plugin.properties", "displayName=Zulrah helper\nplugins=com.example.Missing\n"
			+ "build=standard\n");
		List<String> blockers = titles(HubCheck.Level.BLOCKER);
		assertTrue(blockers.containsAll(List.of("Missing author", "Plugin class not found", "Extra dependency",
			"Compiled file in the project")));
		assertTrue(titles(HubCheck.Level.WARNING).contains("Mentions \"Zulrah\""));
	}

	@Test
	public void tellsBundledResourcesFromTheNetwork() throws IOException
	{
		plugin("\tvoid a() throws Exception\n\t{\n\t\tgetClass().getResource(\"a\").openStream();\n\t\tbar.setHidden(hide);\n\t}");
		assertTrue(titles(HubCheck.Level.BLOCKER).isEmpty());
		assertTrue(titles(HubCheck.Level.NOTE).contains("Shows or hides interface"));
		plugin("\tvoid a() throws Exception\n\t{\n\t\tnew URL(address).openStream();\n\t}");
		assertTrue(titles(HubCheck.Level.BLOCKER).contains("Network client other than OkHttp"));
	}

	@Test
	public void readsGitHubRemotes()
	{
		String expected = "https://github.com/someone/my-plugin.git";
		assertEquals(expected, HubSubmission.cloneUrl("git@github.com:someone/my-plugin.git"));
		assertEquals(expected, HubSubmission.cloneUrl("https://token@github.com/someone/my-plugin"));
		assertNull(HubSubmission.cloneUrl("https://gitlab.com/someone/my-plugin.git"));
		assertEquals("my-thing", HubSubmission.manifestName("My Thing!"));
	}

	@Test
	public void wantsARepository() throws IOException
	{
		assertEquals(1, HubSubmission.read(folder.getRoot()).problems.size());
	}
}
