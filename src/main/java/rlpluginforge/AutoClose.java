package rlpluginforge;

import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import javax.swing.text.BadLocationException;
import javax.swing.text.JTextComponent;

/** Adds the closing half of brackets and quotes as they are typed. */
final class AutoClose extends KeyAdapter
{
	private static final String OPENERS = "([{\"'";
	private static final String CLOSERS = ")]}\"'";

	private final JTextComponent area;

	AutoClose(JTextComponent area)
	{
		this.area = area;
	}

	@Override
	public void keyTyped(KeyEvent e)
	{
		boolean shortcut = (e.getModifiersEx() & InputEvent.CTRL_DOWN_MASK) != 0
			&& (e.getModifiersEx() & InputEvent.ALT_DOWN_MASK) == 0;
		if (!e.isConsumed() && !shortcut && area.isEditable() && typed(area, e.getKeyChar()))
		{
			e.consume();
		}
	}

	@Override
	public void keyPressed(KeyEvent e)
	{
		// Already used, eg by autocomplete
		if (e.isConsumed() || !area.isEditable() || e.getModifiersEx() != 0)
		{
			return;
		}
		if (e.getKeyCode() == KeyEvent.VK_BACK_SPACE && backspace(area)
			|| e.getKeyCode() == KeyEvent.VK_ENTER && enter(area))
		{
			e.consume();
		}
	}

	/** @return true if the character has been dealt with */
	static boolean typed(JTextComponent area, char c)
	{
		String text = text(area);
		int start = area.getSelectionStart();
		int end = area.getSelectionEnd();
		int open = OPENERS.indexOf(c);

		if (start != end)
		{
			if (open < 0)
			{
				return false;
			}
			// Wrap the selection
			area.replaceSelection(c + text.substring(start, end) + CLOSERS.charAt(open));
			area.select(start + 1, end + 1);
			return true;
		}

		char next = start < text.length() ? text.charAt(start) : '\n';
		char previous = start > 0 ? text.charAt(start - 1) : '\n';
		boolean quote = c == '"' || c == '\'';
		char inside = context(text, start);

		// Typing over a closer which is already there
		if (next == c && CLOSERS.indexOf(c) >= 0)
		{
			boolean over = quote ? inside == c : inside == 0 && balanced(text, start, c);
			if (over)
			{
				area.setCaretPosition(start + 1);
				return true;
			}
		}

		if (open < 0 || inside != 0
			|| !(Character.isWhitespace(next) || ")]};,.".indexOf(next) >= 0)
			|| quote && (Character.isLetterOrDigit(previous) || previous == c || previous == '\\'))
		{
			return false;
		}
		area.replaceSelection("" + c + CLOSERS.charAt(open));
		area.setCaretPosition(start + 1);
		return true;
	}

	/** Backspace inside an empty pair removes both halves. */
	static boolean backspace(JTextComponent area)
	{
		String text = text(area);
		int caret = area.getCaretPosition();
		if (area.getSelectionStart() != area.getSelectionEnd() || caret == 0 || caret >= text.length())
		{
			return false;
		}
		int open = OPENERS.indexOf(text.charAt(caret - 1));
		if (open < 0 || text.charAt(caret) != CLOSERS.charAt(open))
		{
			return false;
		}
		area.select(caret - 1, caret + 1);
		area.replaceSelection("");
		return true;
	}

	/** Enter between braces opens an indented line. */
	static boolean enter(JTextComponent area)
	{
		String text = text(area);
		int caret = area.getCaretPosition();
		if (area.getSelectionStart() != area.getSelectionEnd() || caret == 0 || caret >= text.length()
			|| text.charAt(caret - 1) != '{' || text.charAt(caret) != '}')
		{
			return false;
		}
		int line = text.lastIndexOf('\n', caret - 1) + 1;
		int end = line;
		while (end < caret && (text.charAt(end) == ' ' || text.charAt(end) == '\t'))
		{
			end++;
		}
		String indent = text.substring(line, end);
		String unit = indent.startsWith(" ") ? "    " : "\t";
		area.replaceSelection("\n" + indent + unit + "\n" + indent);
		area.setCaretPosition(caret + 1 + indent.length() + unit.length());
		return true;
	}

	private static String text(JTextComponent area)
	{
		try
		{
			return area.getDocument().getText(0, area.getDocument().getLength());
		}
		catch (BadLocationException e)
		{
			throw new IllegalStateException(e);
		}
	}

	/** The quote the offset is inside, '/' for a line comment, or 0 for code. Looks at one line only. */
	private static char context(String text, int offset)
	{
		char inside = 0;
		for (int i = text.lastIndexOf('\n', offset - 1) + 1; i < offset; i++)
		{
			char c = text.charAt(i);
			if (inside == 0)
			{
				if (c == '"' || c == '\'')
				{
					inside = c;
				}
				else if (c == '/' && i + 1 < offset && text.charAt(i + 1) == '/')
				{
					return '/';
				}
			}
			else if (c == '\\')
			{
				i++;
			}
			else if (c == inside)
			{
				inside = 0;
			}
		}
		return inside;
	}

	/** Whether the current line already has an opener for every closer of this kind */
	private static boolean balanced(String text, int offset, char closer)
	{
		char opener = OPENERS.charAt(CLOSERS.indexOf(closer));
		int start = text.lastIndexOf('\n', offset - 1) + 1;
		int end = text.indexOf('\n', offset);
		int depth = 0;
		for (int i = start; i < (end < 0 ? text.length() : end); i++)
		{
			if (context(text, i) == 0)
			{
				depth += text.charAt(i) == opener ? 1 : text.charAt(i) == closer ? -1 : 0;
			}
		}
		return depth <= 0;
	}
}
