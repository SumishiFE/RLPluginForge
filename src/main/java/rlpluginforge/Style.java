package rlpluginforge;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.prefs.Preferences;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.border.AbstractBorder;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.SyntaxScheme;
import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rtextarea.RTextScrollPane;

/** Applies the current theme and fonts. The colour fields change when the theme does. */
final class Style
{
	static Color WINDOW;
	static Color PANEL;
	static Color BORDER;
	static Color TEXT;
	static Color MUTED;
	static Color ACCENT;
	static Color GREEN;
	static Color ERROR;
	static Color WARNING;

	private static final Preferences prefs = Preferences.userNodeForPackage(Style.class);
	private static final List<Runnable> listeners = new ArrayList<>();
	private static UiTheme theme;

	static
	{
		fields(UiTheme.builtIns().get(0));
	}

	static void install()
	{
		JFrame.setDefaultLookAndFeelDecorated(true);
		JDialog.setDefaultLookAndFeelDecorated(true);
		apply(UiTheme.named(prefs.get("theme", "Islands Dark")), false);
	}

	static UiTheme theme()
	{
		return theme;
	}

	/** Runs after each theme or font change */
	static void onChange(Runnable listener)
	{
		listeners.add(listener);
	}

	/** Switches theme in the open window. */
	static void apply(UiTheme next, boolean remember)
	{
		fields(next);
		if (remember)
		{
			prefs.put("theme", next.name);
		}

		Map<String, String> d = new HashMap<>();
		String window = hex("window");
		String panel = hex("panel");
		String selection = hex("selection");
		d.put("@background", panel);
		d.put("@foreground", hex("text"));
		d.put("@accentColor", hex("accent"));
		d.put("@selectionBackground", selection);
		d.put("@selectionForeground", hex("text"));
		d.put("@selectionInactiveBackground", selection);
		d.put("@disabledForeground", hex("muted"));
		d.put("RLPF.window", window);
		d.put("RLPF.panel", panel);
		d.put("RLPF.muted", hex("muted"));
		d.put("RLPF.success", hex("success"));
		d.put("RLPF.error", hex("error"));
		d.put("Component.borderColor", hex("border"));
		d.put("Component.arc", "10");
		d.put("Button.arc", "10");
		d.put("TextComponent.arc", "10");
		d.put("Component.focusWidth", "0");
		d.put("SplitPane.background", window);
		d.put("SplitPane.dividerSize", "6");
		d.put("SplitPaneDivider.style", "plain");
		d.put("SplitPaneDivider.gripDotCount", "0");
		d.put("ScrollBar.width", "10");
		d.put("ScrollBar.thumbArc", "999");
		d.put("ScrollBar.thumbInsets", "2,2,2,2");
		d.put("ScrollBar.track", panel);
		d.put("ScrollPane.border", "0,0,0,0");
		d.put("Tree.background", panel);
		d.put("Tree.rowHeight", "24");
		d.put("Tree.selectionArc", "10");
		d.put("Tree.selectionInsets", "0,2,0,2");
		d.put("Tree.paintLines", "false");
		d.put("Table.background", panel);
		d.put("Table.rowHeight", "24");
		d.put("TableHeader.background", panel);
		d.put("List.selectionArc", "8");
		d.put("TabbedPane.tabHeight", "34");
		d.put("TabbedPane.tabArc", "10");
		d.put("TabbedPane.tabInsets", "4,10,4,10");
		d.put("TabbedPane.underlineColor", hex("accent"));
		d.put("TabbedPane.selectedBackground", panel);
		d.put("TabbedPane.showTabSeparators", "false");
		d.put("TabbedPane.contentSeparatorHeight", "1");
		d.put("TabbedPane.contentAreaColor", hex("border"));
		d.put("TitlePane.background", window);
		d.put("TitlePane.inactiveBackground", window);
		d.put("TitlePane.unifiedBackground", "false");
		d.put("TitlePane.showIcon", "false");
		d.put("MenuBar.background", window);
		d.put("MenuBar.borderColor", window);
		d.put("PopupMenu.borderInsets", "6,1,6,1");
		FlatLaf.setGlobalExtraDefaults(d);
		FlatLaf.setPreferredFontFamily(installed("Inter", "Segoe UI"));
		if (next.dark)
		{
			FlatDarkLaf.setup();
		}
		else
		{
			FlatLightLaf.setup();
		}
		javax.swing.UIManager.put("defaultFont", new javax.swing.plaf.FontUIResource(installed("Inter", "Segoe UI"),
			Font.PLAIN, 13));
		FlatLaf.updateUI();
		listeners.forEach(Runnable::run);
	}

	private static void fields(UiTheme next)
	{
		theme = next;
		WINDOW = next.get("window");
		PANEL = next.get("panel");
		BORDER = next.get("border");
		TEXT = next.get("text");
		MUTED = next.get("muted");
		ACCENT = next.get("accent");
		GREEN = next.get("success");
		ERROR = next.get("error");
		WARNING = next.get("warning");
	}

	private static String hex(String key)
	{
		return UiTheme.hex(theme.get(key));
	}

	private static String installed(String... families)
	{
		List<String> all = Arrays.asList(
			GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
		for (String family : families)
		{
			if (all.contains(family) || family.equals(Font.MONOSPACED))
			{
				return family;
			}
		}
		return Font.DIALOG;
	}

	private static List<String> codeFonts;

	/** Installed fonts fit for code: every character the same width */
	static List<String> codeFonts()
	{
		if (codeFonts == null)
		{
			codeFonts = new ArrayList<>();
			for (String family : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames())
			{
				if (isCodeFont(family))
				{
					codeFonts.add(family);
				}
			}
		}
		return codeFonts;
	}

	static boolean isCodeFont(String family)
	{
		Font font = new Font(family, Font.PLAIN, 24);
		// Symbol fonts can be fixed width too, but can't show code
		if (font.canDisplayUpTo("AZaz09{}[]();_") != -1 || family.matches(".*(dings|Symbol|Emoji|Icons|Assets).*"))
		{
			return false;
		}
		java.awt.font.FontRenderContext context = new java.awt.font.FontRenderContext(null, true, true);
		double width = font.getStringBounds("i", context).getWidth();
		for (String c : new String[]{"W", "M", ".", " ", "0", "_"})
		{
			if (Math.abs(font.getStringBounds(c, context).getWidth() - width) > 0.1)
			{
				return false;
			}
		}
		return width > 0;
	}

	static Font codeFont()
	{
		String fallback = installed("JetBrains Mono", "Cascadia Code", "Consolas", Font.MONOSPACED);
		String family = prefs.get("codeFont", fallback);
		// A font chosen before the list was limited to code fonts
		return new Font(isCodeFont(family) ? family : fallback, Font.PLAIN, codeSize());
	}

	static int codeSize()
	{
		return prefs.getInt("codeSize", 14);
	}

	static void setCodeFont(String family, int size)
	{
		prefs.put("codeFont", family);
		prefs.putInt("codeSize", size);
		listeners.forEach(Runnable::run);
	}

	/** Follows the theme: the style is resolved again whenever the look and feel updates. */
	static <T extends JComponent> T styled(T component, String style)
	{
		component.putClientProperty("FlatLaf.style", style);
		return component;
	}

	/** A rounded tool window or editor area floating on the window background */
	static JPanel island(Component content)
	{
		JPanel island = new JPanel(new java.awt.BorderLayout())
		{
			@Override
			protected void paintComponent(Graphics graphics)
			{
				Graphics2D g = (Graphics2D) graphics.create();
				g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g.setColor(WINDOW);
				g.fillRect(0, 0, getWidth(), getHeight());
				g.setColor(PANEL);
				g.fillRoundRect(0, 0, getWidth(), getHeight(), 18, 18);
				g.dispose();
			}
		};
		island.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 5, 7, 5));
		island.add(content);
		island.setMinimumSize(new java.awt.Dimension(0, 0));
		return island;
	}

	/** A one pixel line along the top, in the current border colour */
	static AbstractBorder topLine(int padding)
	{
		return new AbstractBorder()
		{
			@Override
			public void paintBorder(Component c, Graphics g, int x, int y, int width, int height)
			{
				g.setColor(BORDER);
				g.fillRect(x, y, width, 1);
			}

			@Override
			public Insets getBorderInsets(Component c, Insets insets)
			{
				insets.set(padding + 1, padding * 3, padding, padding * 3);
				return insets;
			}
		};
	}

	static void editor(RTextScrollPane scroll, RSyntaxTextArea text)
	{
		Supplier<Font> code = Style::codeFont;
		Font font = code.get();
		text.setFont(font);
		text.setBackground(PANEL);
		text.setForeground(TEXT);
		text.setCaretColor(TEXT);
		text.setCurrentLineHighlightColor(theme.get("currentLine"));
		text.setSelectionColor(theme.get("selection"));
		text.setUseSelectedTextColor(false);
		text.setFadeCurrentLineHighlight(false);
		text.setMatchedBracketBGColor(theme.get("selection"));
		text.setMatchedBracketBorderColor(theme.get("selection"));
		text.setMarginLineColor(BORDER);
		text.setAntiAliasingEnabled(true);

		SyntaxScheme scheme = text.getSyntaxScheme();
		for (int i = 0; i < scheme.getStyleCount(); i++)
		{
			if (scheme.getStyle(i) != null)
			{
				scheme.getStyle(i).foreground = TEXT;
				scheme.getStyle(i).background = null;
				scheme.getStyle(i).font = font;
				scheme.getStyle(i).underline = false;
			}
		}
		color(scheme, "keyword", Token.RESERVED_WORD, Token.RESERVED_WORD_2, Token.DATA_TYPE, Token.LITERAL_BOOLEAN);
		color(scheme, "string", Token.LITERAL_STRING_DOUBLE_QUOTE, Token.LITERAL_CHAR, Token.LITERAL_BACKQUOTE);
		color(scheme, "number", Token.LITERAL_NUMBER_DECIMAL_INT, Token.LITERAL_NUMBER_FLOAT,
			Token.LITERAL_NUMBER_HEXADECIMAL);
		color(scheme, "comment", Token.COMMENT_EOL, Token.COMMENT_MULTILINE, Token.COMMENT_DOCUMENTATION,
			Token.COMMENT_KEYWORD, Token.COMMENT_MARKUP);
		color(scheme, "annotation", Token.ANNOTATION);
		// The highlighter's "function" is any java.lang class, which IntelliJ leaves plain
		scheme.getStyle(Token.FUNCTION).foreground = TEXT;
		Font italic = font.deriveFont(Font.ITALIC);
		color(scheme, "field", JavaDocument.FIELD, JavaDocument.CONSTANT);
		color(scheme, "method", JavaDocument.DECLARATION);
		scheme.getStyle(JavaDocument.STATIC_CALL).foreground = TEXT;
		scheme.getStyle(JavaDocument.CONSTANT).font = italic;
		scheme.getStyle(JavaDocument.STATIC_CALL).font = italic;
		text.revalidate();
		text.repaint();

		scroll.setBorder(null);
		scroll.getViewport().setBackground(PANEL);
		scroll.getGutter().setBackground(PANEL);
		scroll.getGutter().setBorderColor(BORDER);
		scroll.getGutter().setLineNumberColor(MUTED);
		scroll.getGutter().setLineNumberFont(font.deriveFont(font.getSize2D() - 2));
		scroll.getGutter().setFoldBackground(PANEL);
		scroll.getGutter().setArmedFoldBackground(PANEL);
		scroll.getGutter().setFoldIndicatorForeground(MUTED);
	}

	private static void color(SyntaxScheme scheme, String key, int... types)
	{
		for (int type : types)
		{
			scheme.getStyle(type).foreground = theme.get(key);
		}
	}
}
