package rlpluginforge;

import java.io.File;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class FolderPickerTest
{
	@Test
	public void prefersTheDesktopsOwnDialog()
	{
		File start = new File("project");
		assertEquals("kdialog", FolderPicker.linuxCommand(start, "KDE", p -> true).get(0));
		assertEquals("zenity", FolderPicker.linuxCommand(start, "GNOME", p -> true).get(0));
		assertEquals("zenity", FolderPicker.linuxCommand(start, "KDE", p -> p.equals("zenity")).get(0));
		assertNull(FolderPicker.linuxCommand(start, null, p -> false));
	}
}
