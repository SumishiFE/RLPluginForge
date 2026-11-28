package rlpluginforge;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class IdIndexTest
{
	private static final String SOURCE = String.join("\n",
		"public final class InterfaceID",
		"{",
		"	/**",
		"	 * Cannon base",
		"	 */",
		"	public static final int TWPART1 = 6;",
		"	public static final int PLAIN = -1;",
		"	public static final class Bankmain",
		"	{",
		"		public static final int ITEMS = 0x000c_000d;",
		"	}",
		"	public static final int AFTER = 7;",
		"}");

	private static List<IdIndex.Entry> parse() throws IOException
	{
		return IdIndex.parse(new StringReader(SOURCE));
	}

	@Test
	public void readsConstantsLabelsAndNesting() throws IOException
	{
		List<IdIndex.Entry> entries = parse();
		assertEquals(4, entries.size());
		assertEquals("Cannon base", entries.get(0).label);
		assertEquals("", entries.get(1).label);
		assertEquals(-1, entries.get(1).value);
		assertEquals("InterfaceID.Bankmain.ITEMS", entries.get(2).reference);
		assertEquals(0x000c000d, entries.get(2).value);
		assertEquals("InterfaceID.AFTER", entries.get(3).reference);
	}

	@Test
	public void searchesByNameAndNumber() throws IOException
	{
		IdIndex index = new IdIndex(parse());
		assertEquals("InterfaceID.TWPART1", index.search("base cannon", null, 10).get(0).reference);
		assertEquals("InterfaceID.AFTER", index.search("7", null, 10).get(0).reference);
		assertEquals(0, index.search("cannon", "ItemID", 10).size());
	}

	@Test
	public void addsImportAfterExistingOnes() throws IOException
	{
		String java = "package a;\n\nimport java.util.List;\n\nclass A {}\n";
		JavaImports.Insertion insertion = JavaImports.plan(java, parse().get(0));
		assertEquals("InterfaceID.TWPART1", insertion.reference);
		assertEquals("import net.runelite.api.gameval.InterfaceID;", insertion.importLine);
		assertEquals(java.indexOf("\nclass") , JavaImports.importOffset(java));
	}

	@Test
	public void qualifiesWhenNameIsTaken() throws IOException
	{
		JavaImports.Insertion insertion = JavaImports.plan("import net.runelite.api.InterfaceID;\n", parse().get(0));
		assertEquals("net.runelite.api.gameval.InterfaceID.TWPART1", insertion.reference);
		assertNull(insertion.importLine);
	}
}
