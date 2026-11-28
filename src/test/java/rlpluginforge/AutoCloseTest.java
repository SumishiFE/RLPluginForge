package rlpluginforge;

import javax.swing.JTextArea;
import javax.swing.text.DefaultCaret;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AutoCloseTest
{
	/** A text area with the caret where the | is */
	private static JTextArea area(String marked)
	{
		JTextArea area = new JTextArea(marked.replace("|", ""));
		// Tests aren't on the Swing thread, where the caret would follow edits by itself
		((DefaultCaret) area.getCaret()).setUpdatePolicy(DefaultCaret.ALWAYS_UPDATE);
		area.setCaretPosition(marked.indexOf('|'));
		return area;
	}

	private static String marked(JTextArea area)
	{
		return new StringBuilder(area.getText()).insert(area.getCaretPosition(), '|').toString();
	}

	private static String type(String before, char c)
	{
		JTextArea area = area(before);
		if (!AutoClose.typed(area, c))
		{
			area.replaceSelection(String.valueOf(c));
		}
		return marked(area);
	}

	@Test
	public void closesBracketsAndQuotes()
	{
		assertEquals("foo(|)", type("foo|", '('));
		assertEquals("a[|]", type("a|", '['));
		assertEquals("x = \"|\"", type("x = |", '"'));
		assertEquals("foo(bar(|))", type("foo(bar|)", '('));
	}

	@Test
	public void leavesCodeStringsAndCommentsAlone()
	{
		assertEquals("(|name", type("|name", '('));
		assertEquals("\"a (|\"", type("\"a |\"", '('));
		assertEquals("// don'|", type("// don|", '\''));
		assertEquals("don'|", type("don|", '\''));
	}

	@Test
	public void typesOverClosers()
	{
		assertEquals("foo()|", type("foo(|)", ')'));
		assertEquals("\"hi\"|", type("\"hi|\"", '"'));
		// One closer short, so another is wanted
		assertEquals("foo(bar()|)", type("foo(bar(|)", ')'));
	}

	@Test
	public void backspaceAndEnter()
	{
		JTextArea pair = area("f(|)");
		assertTrue(AutoClose.backspace(pair));
		assertEquals("f|", marked(pair));

		JTextArea braces = area("\tif (x) {|}");
		assertTrue(AutoClose.enter(braces));
		assertEquals("\tif (x) {\n\t\t|\n\t}", marked(braces));

		assertFalse(AutoClose.enter(area("a|b")));
	}
}
