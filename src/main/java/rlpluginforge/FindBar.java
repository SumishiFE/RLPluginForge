package rlpluginforge;

import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rtextarea.SearchContext;
import org.fife.ui.rtextarea.SearchEngine;

/** Ctrl+F: search the open file. Enter for the next match, Shift+Enter for the previous, Esc to close. */
final class FindBar extends JPanel
{
	private final Supplier<RSyntaxTextArea> target;
	private final JTextField query = new JTextField(28);
	private final JCheckBox matchCase = new JCheckBox("Match case");
	private final JCheckBox words = new JCheckBox("Words");
	private final JCheckBox regex = new JCheckBox("Regex");
	private final JLabel count = new JLabel();
	private RSyntaxTextArea marked;

	FindBar(Supplier<RSyntaxTextArea> target)
	{
		super(new FlowLayout(FlowLayout.LEFT, 6, 3));
		this.target = target;
		query.putClientProperty("JTextField.placeholderText", "Find in file");

		add(query);
		add(button("↑", "Previous (Shift+Enter)", () -> find(false)));
		add(button("↓", "Next (Enter)", () -> find(true)));
		add(matchCase);
		add(words);
		add(regex);
		add(count);
		add(button("×", "Close (Esc)", this::close));
		setVisible(false);

		query.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				search();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				search();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
			}
		});
		matchCase.addActionListener(e -> search());
		words.addActionListener(e -> search());
		regex.addActionListener(e -> search());

		key(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "next", () -> find(true));
		key(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, KeyEvent.SHIFT_DOWN_MASK), "previous", () -> find(false));
		key(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close", this::close);
	}

	void open()
	{
		RSyntaxTextArea text = target.get();
		if (text == null)
		{
			return;
		}
		String selected = text.getSelectedText();
		setVisible(true);
		if (selected != null && selected.indexOf('\n') < 0)
		{
			query.setText(selected);
		}
		query.selectAll();
		query.requestFocusInWindow();
		search();
		revalidate();
	}

	void close()
	{
		if (!isVisible())
		{
			return;
		}
		setVisible(false);
		clearMarks();
		RSyntaxTextArea text = target.get();
		if (text != null)
		{
			text.requestFocusInWindow();
		}
	}

	/** Re-marks after switching tabs */
	void refresh()
	{
		if (isVisible())
		{
			search();
		}
	}

	/** Highlights every match and selects the first one from the cursor */
	private void search()
	{
		clearMarks();
		RSyntaxTextArea text = target.get();
		if (text == null || !isVisible())
		{
			return;
		}
		// Start from the beginning of the selection, so typing more extends the same match
		text.setCaretPosition(text.getSelectionStart());
		find(true);
	}

	private void find(boolean forward)
	{
		RSyntaxTextArea text = target.get();
		if (text == null)
		{
			return;
		}
		String wanted = query.getText();
		if (wanted.isEmpty())
		{
			count.setText("");
			clearMarks();
			return;
		}
		SearchContext context = new SearchContext(wanted, matchCase.isSelected());
		context.setWholeWord(words.isSelected());
		context.setRegularExpression(regex.isSelected());
		context.setSearchForward(forward);
		context.setSearchWrap(true);
		context.setMarkAll(true);
		try
		{
			text.setMarkAllHighlightColor(Style.theme().get("selection"));
			boolean found = SearchEngine.find(text, context).wasFound();
			marked = text;
			int total = SearchEngine.markAll(text, context).getMarkedCount();
			count.setText(found ? total + (total == 1 ? " match" : " matches") : "No matches");
		}
		catch (RuntimeException e)
		{
			// Half typed regular expressions
			count.setText("Invalid pattern");
		}
	}

	private void clearMarks()
	{
		if (marked != null)
		{
			SearchContext none = new SearchContext();
			none.setMarkAll(false);
			SearchEngine.markAll(marked, none);
			marked = null;
		}
	}

	private static JButton button(String label, String tip, Runnable action)
	{
		JButton button = Header.button(label, null, tip);
		button.addActionListener(e -> action.run());
		return button;
	}

	private void key(KeyStroke stroke, String name, Runnable action)
	{
		query.getInputMap(JComponent.WHEN_FOCUSED).put(stroke, name);
		query.getActionMap().put(name, new AbstractAction()
		{
			@Override
			public void actionPerformed(ActionEvent e)
			{
				action.run();
			}
		});
	}
}
