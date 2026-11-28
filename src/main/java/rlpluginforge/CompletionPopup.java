package rlpluginforge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Window;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JList;
import javax.swing.JScrollPane;
import javax.swing.JWindow;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.text.BadLocationException;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;

/** Autocomplete for one editor. Appears while typing, or on Ctrl+Space. */
final class CompletionPopup
{
	private static final int MAX_ITEMS = 100;

	private final RSyntaxTextArea text;
	private final File file;
	private final JavaLanguageService java;
	private final Runnable flush;
	private final DefaultListModel<JsonObject> model = new DefaultListModel<>();
	private final JList<JsonObject> list = new JList<>(model);
	private final Timer delay = new Timer(80, e -> request());
	private JWindow window;
	/** Ignores replies to anything but the newest request */
	private int sequence;

	CompletionPopup(RSyntaxTextArea text, File file, JavaLanguageService java, Runnable flush)
	{
		this.text = text;
		this.file = file;
		this.java = java;
		this.flush = flush;
		delay.setRepeats(false);

		list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		list.setFixedCellHeight(22);
		list.setCellRenderer(new DefaultListCellRenderer()
		{
			@Override
			public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean selected,
				boolean focus)
			{
				JsonObject item = (JsonObject) value;
				super.getListCellRendererComponent(l, item.get("label").getAsString(), index, selected, focus);
				setIcon(Icons.completion(item.has("kind") ? item.get("kind").getAsInt() : 0));
				return this;
			}
		});
		list.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				int index = list.locationToIndex(e.getPoint());
				if (index >= 0)
				{
					list.setSelectedIndex(index);
					accept();
				}
			}
		});

		text.addKeyListener(new KeyAdapter()
		{
			@Override
			public void keyPressed(KeyEvent e)
			{
				onPressed(e);
			}

			@Override
			public void keyTyped(KeyEvent e)
			{
				char c = e.getKeyChar();
				if ((e.getModifiersEx() & InputEvent.CTRL_DOWN_MASK) != 0 || !text.isEditable())
				{
					return;
				}
				if (c == '.' || Character.isJavaIdentifierPart(c) && !Character.isIdentifierIgnorable(c)
					|| c == '\b' && isShowing())
				{
					delay.restart();
				}
				else if (c != '\n' && c != '\t')
				{
					hide();
				}
			}
		});
		text.addFocusListener(new FocusAdapter()
		{
			@Override
			public void focusLost(FocusEvent e)
			{
				hide();
			}
		});
		text.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				hide();
			}
		});
	}

	private boolean isShowing()
	{
		return window != null && window.isVisible();
	}

	private void onPressed(KeyEvent e)
	{
		if (e.getKeyCode() == KeyEvent.VK_SPACE && (e.getModifiersEx() & InputEvent.CTRL_DOWN_MASK) != 0)
		{
			e.consume();
			request();
			return;
		}
		if (!isShowing())
		{
			return;
		}
		switch (e.getKeyCode())
		{
			case KeyEvent.VK_DOWN:
				select(list.getSelectedIndex() + 1);
				break;
			case KeyEvent.VK_UP:
				select(list.getSelectedIndex() - 1);
				break;
			case KeyEvent.VK_ENTER:
			case KeyEvent.VK_TAB:
				accept();
				break;
			case KeyEvent.VK_ESCAPE:
				hide();
				break;
			case KeyEvent.VK_LEFT:
			case KeyEvent.VK_RIGHT:
			case KeyEvent.VK_HOME:
			case KeyEvent.VK_END:
				hide();
				return;
			default:
				return;
		}
		e.consume();
	}

	private void select(int index)
	{
		int next = Math.floorMod(index, model.size());
		list.setSelectedIndex(next);
		list.ensureIndexIsVisible(next);
	}

	private void request()
	{
		delay.stop();
		if (!text.isEditable())
		{
			return;
		}
		if (!java.isReady())
		{
			sequence++;
			show(Completions.words(text.getText(), text.getCaretPosition()));
			return;
		}
		flush.run();
		int caret = text.getCaretPosition();
		int line = text.getCaretLineNumber();
		int column = text.getCaretOffsetFromLineStart();
		int mine = ++sequence;
		java.completion(file, line, column).orTimeout(10, TimeUnit.SECONDS).whenComplete((result, error) ->
			SwingUtilities.invokeLater(() ->
			{
				if (mine != sequence || error != null || caret != text.getCaretPosition() || !text.isFocusOwner())
				{
					return;
				}
				show(result);
			}));
	}

	private void show(JsonElement result)
	{
		List<JsonObject> items = new ArrayList<>();
		JavaLanguageService.items(result).forEach(i -> items.add(i.getAsJsonObject()));
		items.sort(Comparator.comparing(i -> i.has("sortText") ? i.get("sortText").getAsString()
			: i.get("label").getAsString()));
		if (items.isEmpty())
		{
			hide();
			return;
		}
		model.clear();
		items.stream().limit(MAX_ITEMS).forEach(model::addElement);
		list.setSelectedIndex(0);
		list.ensureIndexIsVisible(0);

		Window owner = SwingUtilities.getWindowAncestor(text);
		if (window == null)
		{
			window = new JWindow(owner);
			window.setFocusableWindowState(false);
			JScrollPane scroll = new JScrollPane(list);
			scroll.setBorder(BorderFactory.createLineBorder(Style.BORDER));
			window.add(scroll);
		}
		window.setSize(new Dimension(460, Math.min(10, model.size()) * 22 + 4));
		try
		{
			var at = text.modelToView2D(text.getCaretPosition()).getBounds();
			var point = at.getLocation();
			point.y += at.height;
			SwingUtilities.convertPointToScreen(point, text);
			window.setLocation(point);
			window.setVisible(true);
		}
		catch (BadLocationException e)
		{
			hide();
		}
	}

	void hide()
	{
		delay.stop();
		sequence++;
		if (window != null)
		{
			window.setVisible(false);
		}
	}

	private void accept()
	{
		JsonObject item = list.getSelectedValue();
		hide();
		if (item == null)
		{
			return;
		}
		int caret = text.getCaretPosition();
		// Resolving fills in the import to add
		JsonObject resolved = item;
		try
		{
			JsonElement reply = java.resolve(item).get(2, TimeUnit.SECONDS);
			if (reply.isJsonObject())
			{
				resolved = reply.getAsJsonObject();
			}
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
		}
		catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e)
		{
			// Insert without the extra edits
		}
		Completions.apply(text, resolved, caret);
	}
}
