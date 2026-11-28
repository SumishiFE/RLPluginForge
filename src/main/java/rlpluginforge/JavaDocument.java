package rlpluginforge;

import java.util.Map;
import java.util.TreeMap;
import javax.swing.event.DocumentEvent;
import javax.swing.text.Segment;
import org.fife.ui.rsyntaxtextarea.RSyntaxDocument;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rsyntaxtextarea.TokenImpl;
import org.fife.ui.rsyntaxtextarea.TokenTypes;
import org.fife.ui.rsyntaxtextarea.modes.JavaTokenMaker;

/**
 * A Java document which can colour names by what they are, as IntelliJ does. The plain highlighter only sees
 * words; the language server says which are constants, fields and so on.
 */
final class JavaDocument extends RSyntaxDocument
{
	// Token types the Java highlighter never produces, borrowed for the extra styles
	static final int CONSTANT = TokenTypes.MARKUP_TAG_DELIMITER;
	static final int FIELD = TokenTypes.MARKUP_TAG_NAME;
	static final int STATIC_CALL = TokenTypes.MARKUP_TAG_ATTRIBUTE;
	static final int DECLARATION = TokenTypes.MARKUP_TAG_ATTRIBUTE_VALUE;

	/** What the language server said about the name starting at each offset */
	private TreeMap<Integer, Integer> known = new TreeMap<>();
	private boolean analysed;
	private final JavaTokenMaker maker = new JavaTokenMaker()
	{
		@Override
		public Token getTokenList(Segment text, int initialTokenType, int startOffset)
		{
			Token first = super.getTokenList(text, initialTokenType, startOffset);
			for (Token t = first; t != null && t.isPaintable(); t = t.getNextToken())
			{
				recolour((TokenImpl) t);
			}
			return first;
		}
	};

	JavaDocument()
	{
		super(SyntaxConstants.SYNTAX_STYLE_JAVA);
	}

	/** Call once the text area has been set up with this document. */
	void install()
	{
		setSyntaxStyle(maker);
	}

	/** Replaces what is known about the names, and redraws. */
	void setNames(Map<Integer, Integer> names)
	{
		TreeMap<Integer, Integer> next = new TreeMap<>(names);
		if (analysed && next.equals(known))
		{
			return;
		}
		known = next;
		analysed = true;
		// Splits every line into tokens again
		setSyntaxStyle(maker);
	}

	private void recolour(TokenImpl t)
	{
		int type = t.getType();
		if (type != TokenTypes.IDENTIFIER && type != TokenTypes.FUNCTION && type != TokenTypes.VARIABLE
			&& type != TokenTypes.ANNOTATION)
		{
			return;
		}
		if (analysed)
		{
			Integer name = known.get(t.getOffset());
			if (name != null)
			{
				t.setType(name);
			}
		}
		// Until the server answers, guess at constants from their capitals
		else if (type == TokenTypes.IDENTIFIER && looksConstant(t.getLexeme()))
		{
			t.setType(CONSTANT);
		}
	}

	static boolean looksConstant(String word)
	{
		return word.matches("[A-Z][A-Z0-9]*(_[A-Z0-9]+)+");
	}

	// Keep the known offsets in step with edits until the server is asked again

	@Override
	protected void fireInsertUpdate(DocumentEvent e)
	{
		shift(e.getOffset(), 0, e.getLength());
		super.fireInsertUpdate(e);
	}

	@Override
	protected void fireRemoveUpdate(DocumentEvent e)
	{
		shift(e.getOffset(), e.getLength(), 0);
		super.fireRemoveUpdate(e);
	}

	private void shift(int offset, int removed, int added)
	{
		if (known.isEmpty() || known.lastKey() < offset)
		{
			return;
		}
		Map<Integer, Integer> after = new TreeMap<>(known.tailMap(offset, true));
		known.tailMap(offset, true).clear();
		after.forEach((at, type) ->
		{
			if (at >= offset + removed)
			{
				known.put(at - removed + added, type);
			}
		});
	}
}
