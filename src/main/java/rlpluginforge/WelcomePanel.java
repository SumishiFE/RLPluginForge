package rlpluginforge;

import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;

/** The first launch page: what's here, what to install and how to connect an agent. */
final class WelcomePanel extends JScrollPane
{
	private static final int WIDTH = 560;

	private static final class Page extends JPanel implements Scrollable
	{
		@Override
		public Dimension getPreferredScrollableViewportSize()
		{
			return getPreferredSize();
		}

		@Override
		public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction)
		{
			return 20;
		}

		@Override
		public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction)
		{
			return r.height;
		}

		@Override
		public boolean getScrollableTracksViewportWidth()
		{
			return true;
		}

		@Override
		public boolean getScrollableTracksViewportHeight()
		{
			return false;
		}
	}

	private final Page page = new Page();

	WelcomePanel(Runnable openProject, Runnable cloneRepository, Runnable openAgents, Runnable openThemes)
	{
		page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
		page.setBorder(BorderFactory.createEmptyBorder(28, 36, 36, 36));
		setViewportView(page);
		setBorder(null);

		add(label("Welcome to RLPluginForge", "font: bold +14"));
		add(text("An editor built for writing RuneLite plugins.", "foreground: $RLPF.muted"));
		row(button("Open a plugin project", openProject), button("Clone from GitHub", cloneRepository),
			button("Connect an agent", openAgents),
			button("Choose a theme", openThemes));

		heading("Your setup");
		check(jdk(11) != null, "JDK 11 or newer, to build and run plugins",
			"Temurin JDK 11", "https://adoptium.net/temurin/releases/?version=11");
		check(jdk(21) != null, "JDK 21 or newer, for autocomplete",
			"Temurin JDK 21", "https://adoptium.net/temurin/releases/?version=21");
		check(Files.isDirectory(JavaLanguageService.HOME.resolve("jdtls").resolve("plugins")),
			"Java language server, for autocomplete. Download the .tar.gz and unpack it into "
				+ JavaLanguageService.HOME.resolve("jdtls") + ". Version 1.57.0 runs on JDK 21.",
			"Eclipse JDT LS 1.57.0", "https://download.eclipse.org/jdtls/milestones/1.57.0/");
		check(sourcesPresent(), "RuneLite API sources, for the ID browser. They're in your Gradle cache once an "
			+ "IDE or Gradle task has downloaded them.", null, null);

		heading("Start a plugin");
		link("Example plugin template", "https://github.com/runelite/example-plugin");
		link("RuneLite developer guide", "https://github.com/runelite/runelite/wiki/Developer-Guide");
		link("RuneLite API documentation", "https://static.runelite.net/runelite-api/apidocs/");
		link("Logging in to the dev client with a Jagex account",
			"https://github.com/runelite/runelite/wiki/Using-Jagex-Accounts");
		link("Publishing to the Plugin Hub", "https://github.com/runelite/plugin-hub");

		heading("What you can do");
		shortcut("F5", "Run RuneLite with your plugin");
		shortcut("Ctrl+F10", "Reload your changes into the running client, without restarting it");
		shortcut("Ctrl+F", "Find in the open file");
		shortcut("Ctrl+Shift+F", "Find in every file of the project");
		shortcut("Ctrl+Space", "Autocomplete (also appears as you type)");
		shortcut("Ctrl+B", "Go to definition, including inside the RuneLite API. Ctrl+click works too");
		shortcut("Ctrl+S", "Save. Ctrl+W closes a tab");
		shortcut("Git", "Commit, push, pull and switch branches from the Commit panel on the left");
		shortcut("ID", "Search item, NPC, object and animation IDs, then double click to insert");

		heading("Connect your agent");
		add(text("1. Open the Agents panel (robot icon, top right) and tick \"Allow agents to connect\".", null));
		add(text("2. For Claude Code in a terminal, install its command line tool, then press "
			+ "\"Launch agent in terminal\".", null));
		add(text("3. For another MCP agent, or one you already have open, use \"Copy MCP config (JSON)\" and "
			+ "paste it into the agent's MCP settings.", null));
		add(text("Your agent can then see your open files and errors, search IDs and run builds.",
			"foreground: $RLPF.muted"));
		link("Install Claude Code", "https://code.claude.com/docs/en/setup");
		link("How Claude Code uses MCP servers", "https://code.claude.com/docs/en/mcp");
		row(button("Open the Agents panel", openAgents));
	}

	private void add(JComponent component)
	{
		component.setAlignmentX(LEFT_ALIGNMENT);
		component.setBorder(BorderFactory.createEmptyBorder(3, 0, 3, 0));
		page.add(component);
	}

	private static JLabel label(String message, String style)
	{
		JLabel label = new JLabel(message);
		return style == null ? label : Style.styled(label, style);
	}

	/** A label which wraps */
	private static JLabel text(String message, String style)
	{
		return label("<html><div style='width:" + WIDTH * 3 / 4 + "px'>"
			+ message.replace("&", "&amp;").replace("<", "&lt;") + "</div></html>", style);
	}

	private void heading(String title)
	{
		JLabel heading = label(title, "font: bold +4");
		heading.setAlignmentX(LEFT_ALIGNMENT);
		heading.setBorder(BorderFactory.createEmptyBorder(22, 0, 8, 0));
		page.add(heading);
	}

	private static JButton button(String title, Runnable action)
	{
		JButton button = new JButton(title);
		button.addActionListener(e -> action.run());
		return button;
	}

	private void row(JComponent... parts)
	{
		JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 6));
		for (JComponent part : parts)
		{
			row.add(part);
			row.add(javax.swing.Box.createHorizontalStrut(8));
		}
		row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
		row.setAlignmentX(LEFT_ALIGNMENT);
		page.add(row);
	}

	private void check(boolean found, String what, String linkTitle, String url)
	{
		add(text((found ? "\u2713  " : "\u2717  ") + what,
			found ? "foreground: $RLPF.success" : "foreground: $RLPF.error"));
		if (url != null)
		{
			link(linkTitle, url);
		}
	}

	private void shortcut(String keys, String what)
	{
		add(label("<html><table cellpadding=0><tr><td width=90><b>" + keys + "</b></td><td>" + what
			+ "</td></tr></table></html>", null));
	}

	private void link(String title, String url)
	{
		JButton link = new JButton("<html><u>" + title + "</u></html>");
		link.setToolTipText(url);
		link.putClientProperty("JButton.buttonType", "borderless");
		Style.styled(link, "foreground: $Component.accentColor; margin: 0,0,0,0");
		link.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
		link.addActionListener(e -> browse(url));
		link.setAlignmentX(LEFT_ALIGNMENT);
		link.setHorizontalAlignment(JButton.LEFT);
		link.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));
		link.setMaximumSize(link.getPreferredSize());
		page.add(link);
	}

	private void browse(String url)
	{
		try
		{
			Desktop.getDesktop().browse(new URI(url));
		}
		catch (IOException | URISyntaxException | UnsupportedOperationException e)
		{
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(url), null);
			JOptionPane.showMessageDialog(this, "Couldn't open a browser. The link has been copied:\n" + url);
		}
	}

	private static boolean sourcesPresent()
	{
		try
		{
			return IdIndex.findSourcesJar() != null;
		}
		catch (IOException e)
		{
			return false;
		}
	}

	/** A JDK of at least this version in the usual places, or null */
	private static File jdk(int version)
	{
		Pattern pattern = Pattern.compile("JAVA_VERSION=\"(\\d+)");
		for (String root : new String[]{"C:\\Program Files\\Java", "C:\\Program Files\\Eclipse Adoptium",
			System.getProperty("user.home") + "\\.jdks", "/usr/lib/jvm"})
		{
			Path dir = Paths.get(root);
			if (!Files.isDirectory(dir))
			{
				continue;
			}
			try (Stream<Path> homes = Files.list(dir))
			{
				for (Path home : (Iterable<Path>) homes::iterator)
				{
					Path release = home.resolve("release");
					if (Files.isRegularFile(release))
					{
						Matcher m = pattern.matcher(Files.readString(release));
						if (m.find() && Integer.parseInt(m.group(1)) >= version)
						{
							return home.toFile();
						}
					}
				}
			}
			catch (IOException e)
			{
				// Try the next place
			}
		}
		return Runtime.version().feature() >= version ? new File(System.getProperty("java.home")) : null;
	}
}
