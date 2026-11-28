package rlpluginforge;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.table.AbstractTableModel;

/** The Commit tool window. Nothing is committed or sent anywhere unless a button is pressed. */
final class GitPanel extends JPanel
{
	private interface Work
	{
		/** Runs off the Swing thread and returns what to tell the user */
		String run(File project) throws IOException, InterruptedException;
	}

	private final Supplier<File> project;
	private final BooleanSupplier saveAll;
	private final BiConsumer<String, String> showText;
	private final Consumer<String> branchListener;

	private final CardLayout cards = new CardLayout();
	private final JLabel notice = new JLabel();
	private final JButton noticeButton = new JButton();
	private Runnable noticeAction = () -> {};
	private final Runnable cloneRepository;
	private final Runnable openProject;

	private Git.Status status = new Git.Status();
	/** Files the user has unticked */
	private final Set<String> excluded = new HashSet<>();
	private final JTextArea message = new JTextArea(4, 20);
	private final JTextArea log = new JTextArea(4, 20);
	private final List<JButton> actions = new ArrayList<>();
	private boolean busy;
	private boolean refreshing;
	private File shown;

	private final AbstractTableModel model = new AbstractTableModel()
	{
		@Override
		public int getRowCount()
		{
			return status.changes.size();
		}

		@Override
		public int getColumnCount()
		{
			return 3;
		}

		@Override
		public String getColumnName(int column)
		{
			return column == 0 ? "" : column == 1 ? "File" : "Change";
		}

		@Override
		public Class<?> getColumnClass(int column)
		{
			return column == 0 ? Boolean.class : String.class;
		}

		@Override
		public boolean isCellEditable(int row, int column)
		{
			return column == 0;
		}

		@Override
		public Object getValueAt(int row, int column)
		{
			Git.Change change = status.changes.get(row);
			if (column == 0)
			{
				return !excluded.contains(change.path);
			}
			return column == 1 ? change.path : change.description();
		}

		@Override
		public void setValueAt(Object value, int row, int column)
		{
			String path = status.changes.get(row).path;
			if (Boolean.TRUE.equals(value))
			{
				excluded.remove(path);
			}
			else
			{
				excluded.add(path);
			}
		}
	};

	GitPanel(Supplier<File> project, BooleanSupplier saveAll, BiConsumer<String, String> showText,
		Consumer<String> branchListener, Runnable cloneRepository, Runnable openProject)
	{
		this.cloneRepository = cloneRepository;
		this.openProject = openProject;
		this.project = project;
		this.saveAll = saveAll;
		this.showText = showText;
		this.branchListener = branchListener;
		setLayout(cards);

		JPanel empty = new JPanel(new BorderLayout(0, 10));
		empty.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		JPanel top = new JPanel(new BorderLayout(0, 10));
		top.add(notice, BorderLayout.NORTH);
		top.add(noticeButton, BorderLayout.SOUTH);
		// Getting a different project is always on offer, whatever the notice says
		JPanel others = new JPanel(new GridLayout(0, 1, 0, 6));
		others.add(projectButton("Clone Repository...", cloneRepository));
		others.add(projectButton("Open Project...", openProject));
		JPanel lowerPart = new JPanel(new BorderLayout());
		lowerPart.setBorder(BorderFactory.createEmptyBorder(18, 0, 0, 0));
		lowerPart.add(others, BorderLayout.NORTH);
		empty.add(top, BorderLayout.NORTH);
		empty.add(lowerPart, BorderLayout.CENTER);
		noticeButton.addActionListener(e -> noticeAction.run());
		add(empty, "notice");

		JTable table = new JTable(model);
		table.setShowGrid(false);
		table.getColumnModel().getColumn(0).setMaxWidth(30);
		table.getColumnModel().getColumn(2).setMaxWidth(90);
		table.getColumnModel().getColumn(2).setPreferredWidth(80);
		table.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				int row = table.rowAtPoint(e.getPoint());
				if (e.getClickCount() == 2 && row >= 0 && table.columnAtPoint(e.getPoint()) > 0)
				{
					diff(status.changes.get(row));
				}
			}
		});

		message.setLineWrap(true);
		message.setWrapStyleWord(true);
		message.putClientProperty("JTextField.placeholderText", "Commit message");
		message.setToolTipText("Commit message");
		log.setEditable(false);
		log.setLineWrap(true);
		Style.styled(log, "foreground: $RLPF.muted");

		JPanel buttons = new JPanel(new GridLayout(0, 2, 6, 6));
		buttons.add(action("Commit", () -> commit(false)));
		buttons.add(action("Commit and Push", () -> commit(true)));
		buttons.add(action("Push", this::push));
		buttons.add(action("Pull", this::pull));
		buttons.add(action("Set remote...", this::setRemote));
		buttons.add(action("Refresh", this::refresh));

		JPanel messagePane = new JPanel(new BorderLayout(0, 6));
		messagePane.add(new JLabel("Commit message"), BorderLayout.NORTH);
		messagePane.add(new JScrollPane(message), BorderLayout.CENTER);
		messagePane.add(buttons, BorderLayout.SOUTH);
		JPanel lower = new JPanel(new BorderLayout(0, 6));
		lower.add(messagePane, BorderLayout.CENTER);
		lower.add(new JScrollPane(log), BorderLayout.SOUTH);

		JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(table), lower);
		split.setResizeWeight(0.55);
		split.setBorder(null);
		JPanel switcher = new JPanel(new GridLayout(1, 2, 6, 0));
		switcher.setBorder(BorderFactory.createEmptyBorder(0, 0, 6, 0));
		switcher.add(projectButton("Clone...", cloneRepository));
		switcher.add(projectButton("Open...", openProject));
		JPanel repository = new JPanel(new BorderLayout());
		repository.add(switcher, BorderLayout.NORTH);
		repository.add(split, BorderLayout.CENTER);
		add(repository, "repository");
	}

	/** Unlike the git actions, these stay usable while git is busy */
	private static JButton projectButton(String label, Runnable run)
	{
		JButton button = new JButton(label);
		button.addActionListener(e -> run.run());
		return button;
	}

	private JButton action(String label, Runnable run)
	{
		JButton button = new JButton(label);
		button.addActionListener(e -> run.run());
		actions.add(button);
		return button;
	}

	private void showNotice(String text, String button, Runnable run)
	{
		notice.setText("<html><div style='width:200px'>" + text + "</div></html>");
		noticeButton.setText(button);
		noticeButton.setVisible(button != null);
		noticeAction = run;
		cards.show(this, "notice");
		branchListener.accept(null);
	}

	/** Rereads the state of the repository */
	void refresh()
	{
		File dir = project.get();
		if (dir == null)
		{
			showNotice("Open a project first.", null, () -> {});
			return;
		}
		if (!dir.equals(shown))
		{
			shown = dir;
			excluded.clear();
			message.setText("");
			log.setText("");
		}
		if (Git.executable() == null)
		{
			showNotice("Git isn't installed. Install it, then press Check again.<br><br>https://git-scm.com/downloads",
				"Get Git", () ->
				{
					browse("https://git-scm.com/downloads");
					showNotice("Press the button once Git is installed.", "Check again", this::refresh);
				});
			return;
		}
		if (!new File(dir, ".git").exists())
		{
			showNotice("This project isn't a Git repository yet.", "Create repository", this::init);
			return;
		}
		if (refreshing || busy)
		{
			return;
		}
		refreshing = true;
		new SwingWorker<Git.Result, Void>()
		{
			@Override
			protected Git.Result doInBackground() throws Exception
			{
				return Git.run(dir, "status", "--porcelain=v1", "-z", "--branch", "--untracked-files=all");
			}

			@Override
			protected void done()
			{
				refreshing = false;
				if (!dir.equals(project.get()))
				{
					return;
				}
				try
				{
					Git.Result result = get();
					if (!result.ok())
					{
						showNotice(result.output.replace("<", "&lt;"), "Try again", GitPanel.this::refresh);
						return;
					}
					Git.Status next = Git.parseStatus(result.output);
					boolean same = describe(next).equals(describe(status));
					status = next;
					if (!same)
					{
						model.fireTableDataChanged();
					}
					cards.show(GitPanel.this, "repository");
					branchListener.accept(status.branch);
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
				}
				catch (ExecutionException e)
				{
					showNotice(String.valueOf(e.getCause().getMessage()), "Try again", GitPanel.this::refresh);
				}
			}
		}.execute();
	}

	private static String describe(Git.Status status)
	{
		StringBuilder out = new StringBuilder(status.branch);
		status.changes.forEach(c -> out.append('\n').append(c.state).append(c.path));
		return out.toString();
	}

	/** Runs git work in the background, one piece at a time, then refreshes */
	private void run(String doing, Work work, Runnable onSuccess)
	{
		File dir = project.get();
		if (busy || dir == null)
		{
			return;
		}
		busy = true;
		actions.forEach(b -> b.setEnabled(false));
		log.setText(doing + "...");
		new SwingWorker<String, Void>()
		{
			@Override
			protected String doInBackground() throws Exception
			{
				return work.run(dir);
			}

			@Override
			protected void done()
			{
				busy = false;
				actions.forEach(b -> b.setEnabled(true));
				try
				{
					log.setText(get().trim());
					onSuccess.run();
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
				}
				catch (ExecutionException e)
				{
					log.setText(String.valueOf(e.getCause().getMessage()).trim());
					JOptionPane.showMessageDialog(GitPanel.this, shorten(log.getText()), doing + " failed",
						JOptionPane.ERROR_MESSAGE);
				}
				log.setCaretPosition(0);
				refresh();
			}
		}.execute();
	}

	private static String shorten(String text)
	{
		return text.length() > 1200 ? text.substring(0, 1200) + "..." : text;
	}

	/** Output of a command which must succeed */
	private static String git(File dir, String... arguments) throws IOException, InterruptedException
	{
		Git.Result result = Git.run(dir, arguments);
		if (!result.ok())
		{
			throw new IOException(result.output);
		}
		return result.output;
	}

	private void init()
	{
		run("Creating repository", dir ->
		{
			File ignore = new File(dir, ".gitignore");
			if (!ignore.exists())
			{
				Files.write(ignore.toPath(), "build/\nbin/\n.gradle/\n.idea/\n*.iml\n".getBytes(StandardCharsets.UTF_8));
			}
			return git(dir, "init");
		}, () -> {});
	}

	private void commit(boolean thenPush)
	{
		List<String> paths = new ArrayList<>();
		for (Git.Change change : status.changes)
		{
			if (!excluded.contains(change.path))
			{
				paths.add(change.path);
				if (change.from != null && change.state.indexOf('R') >= 0)
				{
					paths.add(change.from);
				}
			}
		}
		String text = message.getText().trim();
		if (paths.isEmpty() || text.isEmpty())
		{
			log.setText(paths.isEmpty() ? "Tick at least one changed file." : "Write a commit message first.");
			return;
		}
		if (!ensureIdentity() || !saveAll.getAsBoolean())
		{
			return;
		}
		run("Committing", dir ->
		{
			List<String> add = new ArrayList<>(java.util.Arrays.asList("--literal-pathspecs", "add", "-A", "--"));
			add.addAll(paths);
			// A file which is already staged as deleted no longer matches anything to add
			add.removeIf(p -> status.changes.stream().anyMatch(c -> c.state.equals("D ") && c.path.equals(p)));
			if (add.size() > 4)
			{
				git(dir, add.toArray(new String[0]));
			}
			List<String> commit = new ArrayList<>(
				java.util.Arrays.asList("--literal-pathspecs", "commit", "-m", text, "--"));
			commit.addAll(paths);
			return git(dir, commit.toArray(new String[0]));
		}, () ->
		{
			message.setText("");
			if (thenPush)
			{
				// After this refresh has had its turn
				javax.swing.SwingUtilities.invokeLater(this::push);
			}
		});
	}

	/** Git signs every commit with a name and email, so ask for them the first time */
	private boolean ensureIdentity()
	{
		File dir = project.get();
		try
		{
			boolean named = Git.run(dir, "config", "user.name").ok();
			boolean emailed = Git.run(dir, "config", "user.email").ok();
			if (named && emailed)
			{
				return true;
			}
			javax.swing.JTextField name = new javax.swing.JTextField(24);
			javax.swing.JTextField email = new javax.swing.JTextField(24);
			Object[] form = {"Git records who made each commit. This is saved in your Git settings.",
				"Name", name, "Email", email};
			if (JOptionPane.showConfirmDialog(this, form, "Who are you?", JOptionPane.OK_CANCEL_OPTION,
				JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION
				|| !Git.safeArgument(name.getText()) || !Git.safeArgument(email.getText()))
			{
				log.setText("A name and email are needed to commit.");
				return false;
			}
			return Git.run(dir, "config", "--global", "user.name", name.getText().trim()).ok()
				&& Git.run(dir, "config", "--global", "user.email", email.getText().trim()).ok();
		}
		catch (IOException e)
		{
			log.setText(e.getMessage());
			return false;
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			return false;
		}
	}

	private void push()
	{
		File dir = project.get();
		if (dir == null || busy)
		{
			return;
		}
		try
		{
			if (Git.run(dir, "remote").output.trim().isEmpty() && !setRemote())
			{
				return;
			}
		}
		catch (IOException e)
		{
			log.setText(e.getMessage());
			return;
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			return;
		}
		boolean upstream = status.hasUpstream;
		String branch = status.branch;
		run("Pushing", d -> upstream ? git(d, "push") : git(d, "push", "--set-upstream", "origin", branch), () -> {});
	}

	private void pull()
	{
		if (saveAll.getAsBoolean())
		{
			// Never merges or rewrites by itself
			run("Pulling", dir -> git(dir, "pull", "--ff-only"), () -> {});
		}
	}

	/** Asks for the address of the repository to push to. */
	private boolean setRemote()
	{
		File dir = project.get();
		if (dir == null)
		{
			return false;
		}
		try
		{
			Git.Result current = Git.run(dir, "remote", "get-url", "origin");
			String url = (String) JOptionPane.showInputDialog(this,
				"Repository address, eg https://github.com/you/your-plugin.git", "Remote \"origin\"",
				JOptionPane.PLAIN_MESSAGE, null, null, current.ok() ? current.output.trim() : "");
			if (!Git.safeArgument(url))
			{
				return false;
			}
			Git.Result result = Git.run(dir, "remote", current.ok() ? "set-url" : "add", "origin", url.trim());
			log.setText(result.ok() ? "Remote set to " + url.trim() : result.output);
			return result.ok();
		}
		catch (IOException e)
		{
			log.setText(e.getMessage());
			return false;
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			return false;
		}
	}

	private void diff(Git.Change change)
	{
		File dir = project.get();
		String[] text = new String[1];
		run("Comparing", d ->
		{
			if (change.state.equals("??"))
			{
				text[0] = "New file: " + change.path + "\n\n"
					+ new String(Files.readAllBytes(new File(d, change.path).toPath()), StandardCharsets.UTF_8);
			}
			else
			{
				text[0] = git(d, "--literal-pathspecs", "diff", "--no-ext-diff", "--no-textconv", "HEAD", "--",
					change.path);
			}
			return "";
		}, () -> showText.accept(new File(change.path).getName() + ".diff", text[0]));
	}

	/** The branch menu under the title bar button */
	void showBranches(Component under)
	{
		File dir = project.get();
		if (dir == null || Git.executable() == null)
		{
			return;
		}
		JPopupMenu menu = new JPopupMenu();
		javax.swing.JMenuItem create = new javax.swing.JMenuItem("New branch...");
		create.addActionListener(e ->
		{
			String name = JOptionPane.showInputDialog(this, "Name of the new branch");
			if (Git.safeArgument(name) && saveAll.getAsBoolean())
			{
				run("Creating branch", d -> git(d, "switch", "-c", name.trim()), () -> {});
			}
		});
		menu.add(create);
		try
		{
			Git.Result branches = Git.run(dir, "branch", "--format=%(refname:short)");
			if (branches.ok() && !branches.output.trim().isEmpty())
			{
				menu.addSeparator();
				for (String branch : branches.output.trim().split("\r?\n"))
				{
					javax.swing.JMenuItem item = new javax.swing.JMenuItem(branch,
						branch.equals(status.branch) ? Icons.BRANCH : null);
					item.addActionListener(e ->
					{
						if (Git.safeArgument(branch) && saveAll.getAsBoolean())
						{
							run("Switching branch", d -> git(d, "switch", branch), () -> {});
						}
					});
					menu.add(item);
				}
			}
		}
		catch (IOException e)
		{
			log.setText(e.getMessage());
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			return;
		}
		menu.show(under, 0, under.getHeight());
	}

	private void browse(String url)
	{
		try
		{
			Desktop.getDesktop().browse(URI.create(url));
		}
		catch (IOException | UnsupportedOperationException e)
		{
			log.setText("Open " + url);
		}
	}
}
