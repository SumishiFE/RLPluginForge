package rlpluginforge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Cursor;
import java.awt.event.InputEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import javax.swing.JLabel;
import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.SquiggleUnderlineHighlightPainter;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.fife.ui.rtextarea.RTextScrollPane;

final class EditorTabs extends JPanel
{
	private static final long MAX_BYTES = 2_000_000;

	static final class Editor extends RTextScrollPane
	{
		/** Null for a read-only view of a library class */
		final File file;
		final String name;
		final RSyntaxTextArea text;
		private final String lineEnding;
		private final List<Object> squiggles = new ArrayList<>();
		private CompletionPopup completion;
		private Timer sync;
		/** Asks the language server what the names are, to colour them */
		private Timer colouring;
		/** How the language server knows this document, or null if it isn't Java */
		private String uri;
		private long modified;
		private long size;
		boolean dirty;

		Editor(File file, String name, RSyntaxTextArea text, String lineEnding)
		{
			super(text);
			this.file = file;
			this.name = name;
			this.text = text;
			this.lineEnding = lineEnding;
		}

		private void stamp()
		{
			modified = file.lastModified();
			size = file.length();
		}

		String lineEndingName()
		{
			return lineEnding.equals("\n") ? "LF" : "CRLF";
		}

		private boolean changedOnDisk()
		{
			return file != null && file.isFile() && (file.lastModified() != modified || file.length() != size);
		}
	}

	private final JavaLanguageService java;
	private final JTabbedPane tabs = new JTabbedPane(JTabbedPane.TOP, JTabbedPane.SCROLL_TAB_LAYOUT);
	private final CardLayout cards = new CardLayout();
	private final JPanel body = new JPanel(cards);
	private final FindBar findBar = new FindBar(() -> current() == null ? null : current().text);
	private Runnable caretListener = () -> {};

	EditorTabs(JavaLanguageService java)
	{
		super(new BorderLayout());
		this.java = java;
		add(findBar, BorderLayout.NORTH);
		add(body);
		tabs.putClientProperty("JTabbedPane.tabClosable", true);
		tabs.putClientProperty("JTabbedPane.tabCloseCallback",
			(IntConsumer) i ->
		{
			if (tabs.getComponentAt(i) instanceof Editor)
			{
				close((Editor) tabs.getComponentAt(i));
			}
			else
			{
				tabs.remove(i);
			}
		});
		tabs.addChangeListener(e ->
		{
			cards.show(body, tabs.getTabCount() == 0 ? "empty" : "tabs");
			findBar.refresh();
			caretListener.run();
		});

		JPanel empty = new JPanel(new BorderLayout());
		JLabel hint = new JLabel("<html><center>Double click a file to open it<br><br>"
			+ "F5&nbsp; Run RuneLite<br>Ctrl+F&nbsp; Find<br>Ctrl+Shift+F&nbsp; Find in files<br>Ctrl+Space&nbsp; Autocomplete<br>Ctrl+B&nbsp; Go to definition</center></html>",
			SwingConstants.CENTER);
		Style.styled(hint, "foreground: $RLPF.muted");
		empty.add(hint);
		body.add(empty, "empty");
		body.add(tabs, "tabs");

		java.onDiagnostics(() -> editors().forEach(editor ->
		{
			showDiagnostics(editor);
			if (editor.colouring != null)
			{
				editor.colouring.restart();
			}
		}));
	}

	void onCaretChange(Runnable listener)
	{
		caretListener = listener;
	}

	List<Editor> editors()
	{
		List<Editor> list = new ArrayList<>();
		for (int i = 0; i < tabs.getTabCount(); i++)
		{
			if (tabs.getComponentAt(i) instanceof Editor)
			{
				list.add((Editor) tabs.getComponentAt(i));
			}
		}
		return list;
	}

	Editor current()
	{
		return tabs.getSelectedComponent() instanceof Editor ? (Editor) tabs.getSelectedComponent() : null;
	}

	/** The welcome page is a tab alongside the files */
	void showWelcome(Supplier<JComponent> page)
	{
		int index = tabs.indexOfTab("Welcome");
		if (index < 0)
		{
			tabs.addTab("Welcome", page.get());
			index = tabs.indexOfTab("Welcome");
		}
		tabs.setSelectedIndex(index);
		cards.show(body, "tabs");
	}

	/** Applies a changed theme or font to the open editors */
	void restyle()
	{
		for (Editor editor : editors())
		{
			Style.editor(editor, editor.text);
			showDiagnostics(editor);
		}
	}

	void open(File file)
	{
		for (Editor editor : editors())
		{
			if (editor.file != null && JavaLanguageService.key(editor.file).equals(JavaLanguageService.key(file)))
			{
				tabs.setSelectedComponent(editor);
				return;
			}
		}

		String content;
		try
		{
			if (file.length() > MAX_BYTES)
			{
				error(file.getName() + " is too large to open.");
				return;
			}
			content = read(file);
		}
		catch (IOException e)
		{
			error("Can't open " + file.getName() + " as text.");
			return;
		}

		Editor editor = create(file, file.getName(), content);
		editor.stamp();
		RSyntaxTextArea text = editor.text;
		if (file.getName().endsWith(".java"))
		{
			java.open(file, text.getText());
			editor.sync = new Timer(300, e ->
			{
				java.change(file, text.getText());
				editor.colouring.restart();
			});
			editor.sync.setRepeats(false);
			colourNames(editor, JavaLanguageService.key(file).toUri().toString());
			editor.completion = new CompletionPopup(text, file, java, () -> flush(editor));
		}
		// After autocomplete's listener, so that it gets Enter first
		text.addKeyListener(new AutoClose(text));
		if (file.getName().endsWith(".java"))
		{
			// AutoClose handles braces; this would add a second one
			text.setCloseCurlyBraces(false);
		}
		text.getDocument().addDocumentListener(new DocumentListener()
		{
			private void edited()
			{
				setDirty(editor, true);
				if (editor.sync != null)
				{
					editor.sync.restart();
				}
			}

			@Override
			public void insertUpdate(DocumentEvent e)
			{
				edited();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				edited();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
			}
		});
		show(editor);
		showDiagnostics(editor);
	}

	/** UTF-8 only, so binary files can't be corrupted by saving */
	private static String read(File file) throws IOException
	{
		return Files.readString(file.toPath(), StandardCharsets.UTF_8);
	}

	private Editor create(File file, String name, String content)
	{
		boolean isJava = name.endsWith(".java");
		JavaDocument document = isJava ? new JavaDocument() : null;
		RSyntaxTextArea text = isJava ? new RSyntaxTextArea(document) : new RSyntaxTextArea();
		text.setSyntaxEditingStyle(styleFor(name));
		if (isJava)
		{
			document.install();
		}
		text.setCodeFoldingEnabled(true);
		text.setTabSize(4);
		text.setText(content.replace("\r\n", "\n"));
		text.setCaretPosition(0);
		text.discardAllEdits();
		Editor editor = new Editor(file, name, text, content.contains("\r\n") ? "\r\n" : "\n");
		Style.editor(editor, text);
		text.addCaretListener(e -> caretListener.run());
		text.addKeyListener(new KeyAdapter()
		{
			@Override
			public void keyPressed(KeyEvent e)
			{
				if (e.getKeyCode() == KeyEvent.VK_B && (e.getModifiersEx() & InputEvent.CTRL_DOWN_MASK) != 0)
				{
					e.consume();
					goToDefinition(editor);
				}
			}
		});
		text.addMouseMotionListener(new MouseMotionAdapter()
		{
			@Override
			public void mouseMoved(MouseEvent e)
			{
				// A hand shows that Ctrl+click will go somewhere
				boolean link = e.isControlDown() && editor.uri != null
					&& isName(text, text.viewToModel2D(e.getPoint()));
				text.setCursor(Cursor.getPredefinedCursor(link ? Cursor.HAND_CURSOR : Cursor.TEXT_CURSOR));
			}
		});
		text.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseReleased(MouseEvent e)
			{
				if (e.isControlDown() && SwingUtilities.isLeftMouseButton(e))
				{
					text.setCaretPosition(text.viewToModel2D(e.getPoint()));
					goToDefinition(editor);
				}
			}
		});
		text.setToolTipSupplier((area, e) -> problemAt(editor, text.viewToModel2D(e.getPoint())));
		return editor;
	}

	private void show(Editor editor)
	{
		tabs.addTab(editor.name, Icons.file(editor.name), editor);
		tabs.setSelectedComponent(editor);
		cards.show(body, "tabs");
		editor.text.requestFocusInWindow();
	}

	private void flush(Editor editor)
	{
		if (editor.sync != null && editor.sync.isRunning())
		{
			editor.sync.stop();
			java.change(editor.file, editor.text.getText());
		}
	}

	private void showDiagnostics(Editor editor)
	{
		if (editor.file == null)
		{
			return;
		}
		editor.squiggles.forEach(editor.text.getHighlighter()::removeHighlight);
		editor.squiggles.clear();
		for (JavaLanguageService.Diagnostic d : java.diagnostics(editor.file))
		{
			int start = Completions.offset(editor.text, d.line, d.column);
			int end = Completions.offset(editor.text, d.endLine, d.endColumn);
			if (end <= start)
			{
				end = Math.min(start + 1, editor.text.getDocument().getLength());
			}
			try
			{
				editor.squiggles.add(editor.text.getHighlighter().addHighlight(start, end,
					new SquiggleUnderlineHighlightPainter(d.severity == 1 ? Style.ERROR : Style.WARNING)));
			}
			catch (BadLocationException ignored)
			{
				// The text changed since the server looked at it
			}
		}
		editor.text.repaint();
	}

	/** Message of the problem under a document offset, or null */
	private String problemAt(Editor editor, int offset)
	{
		if (editor.file == null)
		{
			return null;
		}
		for (JavaLanguageService.Diagnostic d : java.diagnostics(editor.file))
		{
			if (offset >= Completions.offset(editor.text, d.line, d.column)
				&& offset <= Completions.offset(editor.text, d.endLine, d.endColumn))
			{
				return d.message;
			}
		}
		return null;
	}

	String problemAtCaret()
	{
		Editor editor = current();
		return editor == null ? null : problemAt(editor, editor.text.getCaretPosition());
	}

	private void goToDefinition(Editor editor)
	{
		if (editor.uri == null || !java.isReady())
		{
			return;
		}
		flush(editor);
		java.definition(editor.uri, editor.text.getCaretLineNumber(), editor.text.getCaretOffsetFromLineStart())
			.orTimeout(10, TimeUnit.SECONDS)
			.thenAccept(result -> SwingUtilities.invokeLater(() -> showDefinition(result)));
	}

	private void showDefinition(JsonElement result)
	{
		JsonArray locations = new JsonArray();
		if (result.isJsonArray())
		{
			locations = result.getAsJsonArray();
		}
		else if (result.isJsonObject())
		{
			locations.add(result);
		}
		if (locations.size() == 0)
		{
			return;
		}
		JsonObject location = locations.get(0).getAsJsonObject();
		String uri = location.get("uri").getAsString();
		JsonObject range = location.getAsJsonObject("range");
		var path = JavaLanguageService.toPath(uri);
		if (path != null)
		{
			openAt(path.toFile(), range.getAsJsonObject("start").get("line").getAsInt() + 1);
			select(current(), range);
			return;
		}
		// Inside a library, such as the RuneLite API
		java.classContents(uri).thenAccept(contents -> SwingUtilities.invokeLater(() ->
		{
			if (contents.isJsonNull())
			{
				return;
			}
			String name = uri.replaceFirst("\\?.*", "").replaceFirst(".*/", "").replace(".class", ".java");
			Editor existing = editors().stream().filter(e -> e.file == null && uri.equals(e.uri))
				.findFirst().orElse(null);
			if (existing == null)
			{
				existing = create(null, name, contents.getAsString());
				existing.text.setEditable(false);
				colourNames(existing, uri);
				show(existing);
				existing.colouring.restart();
			}
			tabs.setSelectedComponent(existing);
			goToLine(existing, range.getAsJsonObject("start").get("line").getAsInt() + 1);
			select(existing, range);
		}));
	}

	/** Selects a range the language server gave, and centres it */
	private void select(Editor editor, JsonObject range)
	{
		if (editor == null)
		{
			return;
		}
		int start = Completions.offset(editor.text, range.getAsJsonObject("start"));
		int end = Completions.offset(editor.text, range.getAsJsonObject("end"));
		editor.text.select(start, end);
		centre(editor, start);
	}

	private static void centre(Editor editor, int offset)
	{
		// After layout, as a new tab has no size yet
		SwingUtilities.invokeLater(() ->
		{
			try
			{
				var at = editor.text.modelToView2D(offset);
				if (at != null)
				{
					int height = editor.getViewport().getHeight();
					editor.text.scrollRectToVisible(new java.awt.Rectangle(0,
						Math.max(0, (int) at.getBounds().y - height / 2), 1, height));
				}
			}
			catch (BadLocationException ignored)
			{
				// The text changed in the meantime
			}
		});
	}

	private static boolean isName(RSyntaxTextArea text, int offset)
	{
		return offset >= 0 && offset < text.getDocument().getLength()
			&& Character.isJavaIdentifierPart(text.getText().charAt(offset));
	}

	private void colourNames(Editor editor, String uri)
	{
		editor.uri = uri;
		editor.colouring = new Timer(250, e ->
		{
			if (!java.isReady())
			{
				return;
			}
			String asked = editor.text.getText();
			java.semanticTokens(uri).thenAccept(result -> SwingUtilities.invokeLater(() ->
			{
				// Stale answers would colour the wrong words
				if (result.isJsonObject() && asked.equals(editor.text.getText()))
				{
					JsonArray data = result.getAsJsonObject().getAsJsonArray("data");
					if (data.size() > 0)
					{
						((JavaDocument) editor.text.getDocument()).setNames(
							SemanticNames.decode(data, java.tokenTypes(), java.tokenModifiers(), editor.text));
						showDiagnostics(editor);
					}
				}
			}));
		});
		editor.colouring.setRepeats(false);
		editor.colouring.restart();
	}

	/** A read only tab of generated text, such as a diff */
	void showText(String name, String content)
	{
		editors().stream().filter(e -> e.file == null && e.name.equals(name)).findFirst().ifPresent(this::discard);
		Editor editor = create(null, name, content);
		editor.text.setEditable(false);
		show(editor);
	}

	/** Ctrl+F */
	void find()
	{
		findBar.open();
	}

	/** Opens a project search result and selects the match */
	void openMatch(ProjectSearch.Hit hit)
	{
		openAt(hit.file.toFile(), hit.line);
		Editor editor = current();
		if (editor != null)
		{
			int start = Completions.offset(editor.text, hit.line - 1, hit.column);
			editor.text.select(start, Completions.offset(editor.text, hit.line - 1, hit.column + hit.length));
			centre(editor, start);
		}
	}

	/** Open editors of a file, or of anything inside a folder */
	private List<Editor> under(File file)
	{
		Path path = JavaLanguageService.key(file);
		List<Editor> result = editors();
		result.removeIf(e -> e.file == null || !JavaLanguageService.key(e.file).startsWith(path));
		return result;
	}

	boolean hasUnsavedUnder(File file)
	{
		return under(file).stream().anyMatch(e -> e.dirty);
	}

	boolean saveUnder(File file)
	{
		boolean ok = true;
		for (Editor editor : under(file))
		{
			if (editor.dirty)
			{
				ok &= save(editor);
			}
		}
		return ok;
	}

	/** Closes without asking, returning what was open so it can be reopened elsewhere */
	List<File> closeUnder(File file)
	{
		List<File> closed = new ArrayList<>();
		for (Editor editor : under(file))
		{
			closed.add(editor.file);
			discard(editor);
		}
		return closed;
	}

	/** Open text which differs from disk, so searches see what's on screen */
	Map<Path, String> unsavedText()
	{
		Map<Path, String> result = new HashMap<>();
		editors().stream().filter(e -> e.dirty && e.file != null)
			.forEach(e -> result.put(JavaLanguageService.key(e.file), e.text.getText()));
		return result;
	}

	String selectedText()
	{
		return current() == null ? null : current().text.getSelectedText();
	}

	void openAt(File file, int line)
	{
		if (!file.isFile())
		{
			return;
		}
		open(file);
		Editor editor = current();
		if (editor != null && editor.file != null
			&& JavaLanguageService.key(editor.file).equals(JavaLanguageService.key(file)))
		{
			goToLine(editor, line);
		}
	}

	private void goToLine(Editor editor, int line)
	{
		editor.text.setCaretPosition(Completions.offset(editor.text, Math.max(0, line - 1), 0));
		editor.text.requestFocusInWindow();
	}

	void insertId(IdIndex.Entry entry)
	{
		Editor editor = current();
		if (editor == null || editor.file == null || !editor.name.endsWith(".java"))
		{
			error("Open a Java file first.");
			return;
		}
		JavaImports.Insertion insertion = JavaImports.plan(editor.text.getText(), entry);
		editor.text.beginAtomicEdit();
		try
		{
			editor.text.replaceSelection(insertion.reference);
			if (insertion.importLine != null)
			{
				int offset = JavaImports.importOffset(editor.text.getText());
				editor.text.insert(insertion.importLine + "\n", offset);
			}
		}
		finally
		{
			editor.text.endAtomicEdit();
		}
		editor.text.requestFocusInWindow();
	}

	/** Picks up changes made by agents, git or other programs. Never discards unsaved edits. */
	void reloadChanged()
	{
		for (Editor editor : editors())
		{
			if (editor.dirty || !editor.changedOnDisk())
			{
				continue;
			}
			try
			{
				String content = read(editor.file).replace("\r\n", "\n");
				editor.stamp();
				if (!content.equals(editor.text.getText()))
				{
					int caret = editor.text.getCaretPosition();
					editor.text.setText(content);
					editor.text.setCaretPosition(Math.min(caret, content.length()));
					flush(editor);
				}
				setDirty(editor, false);
			}
			catch (IOException ignored)
			{
				// Probably still being written, try again next time
			}
		}
	}

	void saveCurrent()
	{
		if (current() != null && current().file != null)
		{
			save(current());
		}
	}

	boolean saveAll()
	{
		boolean ok = true;
		for (Editor editor : editors())
		{
			if (editor.dirty)
			{
				ok &= save(editor);
			}
		}
		return ok;
	}

	void closeCurrent()
	{
		if (current() != null)
		{
			close(current());
		}
	}

	boolean confirmCloseAll()
	{
		for (Editor editor : editors())
		{
			if (!confirmClose(editor))
			{
				return false;
			}
		}
		return true;
	}

	void closeFiles()
	{
		editors().forEach(this::discard);
	}

	private void close(Editor editor)
	{
		if (confirmClose(editor))
		{
			discard(editor);
		}
	}

	private void discard(Editor editor)
	{
		if (editor.colouring != null)
		{
			editor.colouring.stop();
		}
		if (editor.completion != null)
		{
			editor.completion.hide();
			editor.sync.stop();
			java.close(editor.file);
		}
		tabs.remove(editor);
	}

	private boolean confirmClose(Editor editor)
	{
		if (!editor.dirty)
		{
			return true;
		}
		tabs.setSelectedComponent(editor);
		int choice = JOptionPane.showConfirmDialog(this, "Save changes to " + editor.name + "?",
			"Unsaved changes", JOptionPane.YES_NO_CANCEL_OPTION);
		if (choice == JOptionPane.YES_OPTION)
		{
			return save(editor);
		}
		return choice == JOptionPane.NO_OPTION;
	}

	private boolean save(Editor editor)
	{
		if (editor.changedOnDisk() && JOptionPane.showConfirmDialog(this,
			editor.name + " was changed by another program. Overwrite it with your version?",
			"File changed", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION)
		{
			return false;
		}
		try
		{
			Files.writeString(editor.file.toPath(), editor.text.getText().replace("\n", editor.lineEnding),
				StandardCharsets.UTF_8);
			editor.stamp();
			setDirty(editor, false);
			flush(editor);
			java.saved(editor.file);
			return true;
		}
		catch (IOException e)
		{
			error("Couldn't save " + editor.name + ": " + e.getMessage());
			return false;
		}
	}

	private void setDirty(Editor editor, boolean dirty)
	{
		editor.dirty = dirty;
		int index = tabs.indexOfComponent(editor);
		if (index >= 0)
		{
			tabs.setTitleAt(index, editor.name + (dirty ? "  •" : ""));
		}
	}

	private void error(String message)
	{
		JOptionPane.showMessageDialog(this, message);
	}

	private static String styleFor(String name)
	{
		if (name.endsWith(".java"))
		{
			return SyntaxConstants.SYNTAX_STYLE_JAVA;
		}
		if (name.endsWith(".gradle"))
		{
			return SyntaxConstants.SYNTAX_STYLE_GROOVY;
		}
		if (name.endsWith(".properties"))
		{
			return SyntaxConstants.SYNTAX_STYLE_PROPERTIES_FILE;
		}
		if (name.endsWith(".md"))
		{
			return SyntaxConstants.SYNTAX_STYLE_MARKDOWN;
		}
		if (name.endsWith(".py"))
		{
			return SyntaxConstants.SYNTAX_STYLE_PYTHON;
		}
		return SyntaxConstants.SYNTAX_STYLE_NONE;
	}
}
