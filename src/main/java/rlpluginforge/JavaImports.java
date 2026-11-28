package rlpluginforge;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decides how to write an ID constant into a Java file. */
final class JavaImports
{
	private static final String PACKAGE = "net.runelite.api.gameval";

	static final class Insertion
	{
		final String reference;
		/** Import to add, or null if none is needed */
		final String importLine;

		Insertion(String reference, String importLine)
		{
			this.reference = reference;
			this.importLine = importLine;
		}
	}

	static Insertion plan(String source, IdIndex.Entry entry)
	{
		String full = PACKAGE + "." + entry.type;
		if (imports(source, Pattern.quote(full)) || imports(source, Pattern.quote(PACKAGE) + "\\.\\*"))
		{
			return new Insertion(entry.reference, null);
		}
		// Another class of the same name is imported, eg the old net.runelite.api.ItemID
		if (imports(source, "[\\w.]+\\." + entry.type))
		{
			return new Insertion(PACKAGE + "." + entry.reference, null);
		}
		return new Insertion(entry.reference, "import " + full + ";");
	}

	/** Where a new import line goes: after the last import, else after the package line. */
	static int importOffset(String source)
	{
		int offset = 0;
		Matcher m = Pattern.compile("(?m)^(?:package|import)\\s[^;\\n]*;[^\\n]*\\n").matcher(source);
		while (m.find())
		{
			offset = m.end();
		}
		return offset;
	}

	private static boolean imports(String source, String namePattern)
	{
		return Pattern.compile("(?m)^import\\s+" + namePattern + "\\s*;").matcher(source).find();
	}
}
