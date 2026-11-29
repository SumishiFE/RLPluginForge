package rlpluginforge;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Scrollable;
import javax.swing.SwingWorker;

/**
 * The checklist before sending a plugin to the Plugin Hub. The pull request details are only given out when the
 * check finds no blockers, every box is ticked and the latest commit is pushed.
 */
final class SubmissionPanel extends JPanel
{
	/** Things no text search can decide */
	static final String[] CHECKLIST = {
		"I searched the Plugin Hub and no existing plugin already does this (or could take it as a contribution).",
		"No boss or raid help: no predicted attacks, attack counters, projectile targets, prayer prompts or "
			+ "automatic places to stand.",
		"No PvP advantage: nothing about opponents, their freezes, prayers or targets, or who can be attacked.",
		"No new menu entries which send actions, and no changed PvP, attack or blackjack options.",
		"No interface unhidden, and no click zones moved or resized.",
		"No automation: no input made for the player, no autotyping, nothing which helps AFK training.",
		"No data about other players collected, shared or served to other programs.",
		"No significant feature locked behind a paid outside service.",
		"No game content or assets significantly changed or simulated, and nothing adult.",
		"I have the right to share all the code and images, and none of it is minified or obfuscated.",
		"I tested this commit in the developer client.",
		"I read every warning above and none of them breaks a rule.",
	};

	/** Keeps its contents to the width of the tool window, so that text wraps */
	private static final class Column extends JPanel implements Scrollable
	{
		@Override
		public Dimension getPreferredScrollableViewportSize()
		{
			return getPreferredSize();
		}

		@Override
		public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction)
		{
			return 16;
		}

		@Override
		public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction)
		{
			return visible.height;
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

	private static final class Report
	{
		List<HubCheck.Finding> findings;
		HubSubmission submission;
	}

	private final Supplier<File> project;
	private final BooleanSupplier save;
	private final BiConsumer<File, Integer> open;

	private final JButton run = new JButton("Run check");
	private final JButton prepare = new JButton("Prepare pull request");
	private final Column results = new Column();
	private final List<JCheckBox> boxes = new ArrayList<>();
	private final JTextArea waiting = text("", "foreground: $RLPF.muted");
	private Report report;
	/** What the boxes were ticked for */
	private String ticked;

	SubmissionPanel(Supplier<File> project, BooleanSupplier save, BiConsumer<File, Integer> open)
	{
		super(new BorderLayout());
		this.project = project;
		this.save = save;
		this.open = open;

		Column page = new Column();
		page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
		page.setBorder(BorderFactory.createEmptyBorder(4, 10, 10, 10));
		results.setLayout(new BoxLayout(results, BoxLayout.Y_AXIS));

		add(page, text("Checks your plugin against the Plugin Hub's and Jagex's rules, as they were on "
			+ HubCheck.CHECKED + ". It can't promise a plugin will be accepted.", "foreground: $RLPF.muted"));
		add(page, run);
		add(page, results);
		add(page, text("Before you submit", "font: bold"));
		for (String item : CHECKLIST)
		{
			JPanel row = new JPanel(new BorderLayout(4, 0));
			JCheckBox box = new JCheckBox();
			box.setVerticalAlignment(JCheckBox.TOP);
			box.addActionListener(e -> update());
			box.getAccessibleContext().setAccessibleName(item);
			boxes.add(box);
			row.add(box, BorderLayout.WEST);
			JTextArea label = text(item, "");
			label.addMouseListener(new MouseAdapter()
			{
				@Override
				public void mouseClicked(MouseEvent e)
				{
					box.doClick();
				}
			});
			row.add(label, BorderLayout.CENTER);
			add(page, row);
		}
		add(page, waiting);
		add(page, prepare);
		add(page, web("Plugin Hub instructions", HubCheck.HUB));
		add(page, web("Rejected and rolled back features", HubCheck.REJECTED));
		add(page, web("Jagex's third party client guidelines", HubCheck.JAGEX));
		add(page, web("Existing Plugin Hub plugins", "https://runelite.net/plugin-hub"));

		JScrollPane scroll = new JScrollPane(page);
		scroll.setBorder(null);
		super.add(scroll, BorderLayout.CENTER);

		run.addActionListener(e -> check(false));
		prepare.addActionListener(e -> check(true));
		update();
	}

	private static void add(JPanel column, JComponent component)
	{
		component.setAlignmentX(Component.LEFT_ALIGNMENT);
		column.add(component);
		column.add(Box.createVerticalStrut(8));
	}

	private static JTextArea text(String content, String style)
	{
		JTextArea area = new JTextArea(content)
		{
			@Override
			public Dimension getMaximumSize()
			{
				return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
			}
		};
		area.setEditable(false);
		area.setFocusable(false);
		area.setLineWrap(true);
		area.setWrapStyleWord(true);
		area.setOpaque(false);
		area.setBorder(null);
		area.setFont(javax.swing.UIManager.getFont("Label.font"));
		if (!style.isEmpty())
		{
			Style.styled(area, style);
		}
		return area;
	}

	private static JButton link(String label, String tip, Runnable action)
	{
		JButton button = new JButton(label);
		button.putClientProperty("JButton.buttonType", "borderless");
		Style.styled(button, "foreground: $Component.accentColor; margin: 0,0,0,0");
		button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		button.setToolTipText(tip);
		button.addActionListener(e -> action.run());
		return button;
	}

	private JButton web(String label, String url)
	{
		return link(label, url, () -> browse(url));
	}

	private void browse(String url)
	{
		try
		{
			Desktop.getDesktop().browse(URI.create(url));
		}
		catch (IOException | UnsupportedOperationException e)
		{
			Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(url), null);
			JOptionPane.showMessageDialog(this, "Couldn't open a browser. The link has been copied:\n" + url);
		}
	}

	/** Forgets the last project's results */
	void reset()
	{
		report = null;
		ticked = null;
		boxes.forEach(b -> b.setSelected(false));
		results.removeAll();
		results.revalidate();
		update();
	}

	void check(boolean thenPrepare)
	{
		File root = project.get();
		if (root == null || !save.getAsBoolean())
		{
			return;
		}
		run.setEnabled(false);
		prepare.setEnabled(false);
		new SwingWorker<Report, Void>()
		{
			@Override
			protected Report doInBackground() throws Exception
			{
				Report result = new Report();
				result.findings = HubCheck.check(root);
				result.submission = HubSubmission.read(root);
				return result;
			}

			@Override
			protected void done()
			{
				run.setEnabled(true);
				if (!root.equals(project.get()))
				{
					return;
				}
				try
				{
					show(get());
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
				}
				catch (ExecutionException e)
				{
					JOptionPane.showMessageDialog(SubmissionPanel.this, "Couldn't check: " + e.getCause().getMessage());
				}
				update();
				if (thenPrepare && prepare.isEnabled())
				{
					offer(root);
				}
			}
		}.execute();
	}

	private void show(Report latest)
	{
		report = latest;
		// Ticks were for the code as it was then
		String now = latest.submission.commit + latest.findings;
		if (ticked != null && !ticked.equals(now))
		{
			boxes.forEach(b -> b.setSelected(false));
		}
		ticked = now;

		results.removeAll();
		long blockers = count(HubCheck.Level.BLOCKER);
		long warnings = count(HubCheck.Level.WARNING);
		add(results, text(blockers + (blockers == 1 ? " blocker, " : " blockers, ") + warnings
			+ (warnings == 1 ? " warning" : " warnings"), "font: bold"));
		for (HubCheck.Finding finding : latest.findings)
		{
			String colour = finding.level == HubCheck.Level.BLOCKER ? "$RLPF.error"
				: finding.level == HubCheck.Level.WARNING ? "#D6A24A" : "$RLPF.muted";
			String heading = (finding.level == HubCheck.Level.BLOCKER ? "Blocker: "
				: finding.level == HubCheck.Level.WARNING ? "Warning: " : "Note: ") + finding.title;
			add(results, text(heading + "\n" + finding.detail, "foreground: " + colour));
			if (finding.file != null && finding.file.isFile())
			{
				JButton at = link(finding.file.getName() + ":" + finding.line, "Go to it",
					() -> open.accept(finding.file, finding.line));
				add(results, at);
			}
		}
		results.revalidate();
		results.repaint();
	}

	private long count(HubCheck.Level level)
	{
		return report.findings.stream().filter(f -> f.level == level).count();
	}

	/** What stands between the plugin and a pull request */
	private List<String> outstanding()
	{
		List<String> list = new ArrayList<>();
		if (report == null)
		{
			list.add("Run the check.");
			return list;
		}
		if (count(HubCheck.Level.BLOCKER) > 0)
		{
			list.add("Fix the blockers.");
		}
		long unticked = boxes.stream().filter(b -> !b.isSelected()).count();
		if (unticked > 0)
		{
			list.add("Tick the " + unticked + " remaining " + (unticked == 1 ? "box." : "boxes."));
		}
		list.addAll(report.submission.problems);
		return list;
	}

	private void update()
	{
		List<String> list = outstanding();
		waiting.setText(list.isEmpty() ? "Ready." : "Still to do:\n• " + String.join("\n• ", list));
		prepare.setEnabled(list.isEmpty() && run.isEnabled());
		revalidate();
		repaint();
	}

	private void offer(File root)
	{
		HubSubmission submission = report.submission;
		Properties properties = HubCheck.properties(root);
		String name = HubSubmission.manifestName(properties.getProperty("displayName", root.getName()));
		JTextArea manifest = new JTextArea(submission.manifest());
		manifest.setEditable(false);
		Object[] message = {
			"In your fork of plugin-hub, add the file plugins/" + name + " containing:",
			manifest,
			"Make that the only change, then open a pull request with a short description.",
		};
		Object[] options = {"Copy and open plugin-hub", "Copy", "Close"};
		int chosen = JOptionPane.showOptionDialog(this, message, "Plugin Hub pull request",
			JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
		if (chosen == 0 || chosen == 1)
		{
			Toolkit.getDefaultToolkit().getSystemClipboard()
				.setContents(new StringSelection(submission.manifest()), null);
		}
		if (chosen == 0)
		{
			browse(HubCheck.HUB);
		}
	}
}
