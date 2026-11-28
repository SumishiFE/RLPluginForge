package rlpluginforge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;
import javax.swing.text.JTextComponent;

/** Applies a completion item from the language server to the text. */
final class Completions
{
	private static final class Change
	{
		final int start;
		final int end;
		final String text;

		Change(int start, int end, String text)
		{
			this.start = start;
			this.end = end;
			this.text = text;
		}
	}

	private static final String[] KEYWORDS = ("abstract boolean break byte case catch char class continue default do "
		+ "double else enum extends final finally float for if implements import instanceof int interface long new "
		+ "package private protected public return short static super switch synchronized this throw throws try void "
		+ "volatile while").split(" ");

	/**
	 * Basic suggestions for when there is no language server: keywords and words already in the file which
	 * start like the one before the caret.
	 */
	static JsonArray words(String source, int caret)
	{
		int start = caret;
		while (start > 0 && Character.isJavaIdentifierPart(source.charAt(start - 1)))
		{
			start--;
		}
		String prefix = source.substring(start, caret);
		JsonArray result = new JsonArray();
		if (prefix.isEmpty())
		{
			return result;
		}
		Set<String> found = new TreeSet<>();
		Matcher m = Pattern.compile("[A-Za-z_$][\\w$]*").matcher(source);
		while (m.find())
		{
			// Not the word being typed
			if (m.start() != start)
			{
				found.add(m.group());
			}
		}
		Collections.addAll(found, KEYWORDS);
		for (String word : found)
		{
			if (word.regionMatches(true, 0, prefix, 0, prefix.length()) && !word.equals(prefix))
			{
				JsonObject item = new JsonObject();
				item.addProperty("label", word);
				result.add(item);
			}
		}
		return result;
	}

	static void apply(JTextComponent area, JsonObject item, int caret)
	{
		String insert;
		int start;
		int end = caret;
		if (item.has("textEdit"))
		{
			JsonObject edit = item.getAsJsonObject("textEdit");
			JsonObject range = edit.getAsJsonObject(edit.has("range") ? "range" : "insert");
			insert = edit.get("newText").getAsString();
			start = offset(area, range.getAsJsonObject("start"));
		}
		else
		{
			insert = item.has("insertText") ? item.get("insertText").getAsString() : item.get("label").getAsString();
			start = caret;
			String source = area.getText();
			while (start > 0 && Character.isJavaIdentifierPart(source.charAt(start - 1)))
			{
				start--;
			}
		}

		int kind = item.has("kind") ? item.get("kind").getAsInt() : 0;
		int caretBack = 0;
		boolean method = kind == 2 || kind == 4;
		String after = area.getText().substring(end);
		if (method && insert.matches("\\w+") && !after.startsWith("(")
			&& !area.getText().substring(0, start).endsWith("::"))
		{
			insert += "()";
			// Leave the caret between the brackets when there are parameters to type
			caretBack = item.get("label").getAsString().contains("()") ? 0 : 1;
		}

		List<Change> changes = new ArrayList<>();
		Change main = new Change(start, end, insert);
		changes.add(main);
		if (item.has("additionalTextEdits"))
		{
			item.getAsJsonArray("additionalTextEdits").forEach(e ->
			{
				JsonObject edit = e.getAsJsonObject();
				JsonObject range = edit.getAsJsonObject("range");
				changes.add(new Change(offset(area, range.getAsJsonObject("start")),
					offset(area, range.getAsJsonObject("end")), edit.get("newText").getAsString()));
			});
		}
		// Work backwards so earlier offsets stay valid
		changes.sort(Comparator.<Change>comparingInt(c -> c.start).reversed());

		int newCaret = start + insert.length() - caretBack;
		var textArea = area instanceof org.fife.ui.rtextarea.RTextArea ? (org.fife.ui.rtextarea.RTextArea) area : null;
		if (textArea != null)
		{
			textArea.beginAtomicEdit();
		}
		try
		{
			for (Change c : changes)
			{
				area.select(c.start, c.end);
				area.replaceSelection(c.text.replace("\r\n", "\n"));
				if (c != main && c.start < start)
				{
					newCaret += c.text.replace("\r\n", "\n").length() - (c.end - c.start);
				}
			}
			area.setCaretPosition(Math.min(newCaret, area.getDocument().getLength()));
		}
		finally
		{
			if (textArea != null)
			{
				textArea.endAtomicEdit();
			}
		}
	}

	/** Document offset of a protocol position, clamped to the text */
	static int offset(JTextComponent area, JsonObject position)
	{
		return offset(area, position.get("line").getAsInt(), position.get("character").getAsInt());
	}

	static int offset(JTextComponent area, int line, int column)
	{
		Element root = area.getDocument().getDefaultRootElement();
		if (line >= root.getElementCount())
		{
			return area.getDocument().getLength();
		}
		Element element = root.getElement(Math.max(0, line));
		int end = Math.min(element.getEndOffset() - 1, area.getDocument().getLength());
		return Math.min(element.getStartOffset() + column, end);
	}

	/** Text of one line, for messages */
	static String lineText(JTextComponent area, int line) throws BadLocationException
	{
		Element element = area.getDocument().getDefaultRootElement().getElement(line);
		return area.getText(element.getStartOffset(), element.getEndOffset() - element.getStartOffset());
	}
}
