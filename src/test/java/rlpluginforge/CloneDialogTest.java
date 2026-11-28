package rlpluginforge;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CloneDialogTest
{
	@Test
	public void acceptsWebAndSshAddressesOnly()
	{
		assertTrue(CloneDialog.validAddress("https://github.com/a/b.git"));
		assertTrue(CloneDialog.validAddress("git@github.com:a/b.git"));
		assertTrue(CloneDialog.validAddress("ssh://git@github.com/a/b"));
		assertFalse(CloneDialog.validAddress("ext::sh -c whoami"));
		assertFalse(CloneDialog.validAddress("--upload-pack=x"));
		assertFalse(CloneDialog.validAddress("https://x/ext::y"));
	}

	@Test
	public void namesTheFolderAfterTheRepository()
	{
		assertEquals("platyplates", CloneDialog.folderName("https://github.com/a/platyplates.git"));
		assertEquals("b", CloneDialog.folderName("git@github.com:b.git/"));
		assertFalse(CloneDialog.validName(".."));
		assertFalse(CloneDialog.validName("a/b"));
		assertTrue(CloneDialog.validName("platyplates"));
	}
}
