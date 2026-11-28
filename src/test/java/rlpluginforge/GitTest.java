package rlpluginforge;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GitTest
{
	@Test
	public void readsStatus()
	{
		Git.Status status = Git.parseStatus(
			"## main...origin/main [ahead 1]\0 M src/A.java\0R  new name.java\0old.java\0?? notes.txt\0");
		assertEquals("main", status.branch);
		assertTrue(status.hasUpstream);
		assertEquals(3, status.changes.size());
		assertEquals("Modified", status.changes.get(0).description());
		assertEquals("new name.java", status.changes.get(1).path);
		assertEquals("old.java", status.changes.get(1).from);
		assertEquals("New", status.changes.get(2).description());
	}

	@Test
	public void readsNewRepositoryAndRefusesOptions()
	{
		Git.Status status = Git.parseStatus("## No commits yet on main\0");
		assertEquals("main", status.branch);
		assertFalse(status.hasUpstream);
		assertFalse(Git.safeArgument("--upload-pack=x"));
		assertTrue(Git.safeArgument("feature/x"));
	}
}
