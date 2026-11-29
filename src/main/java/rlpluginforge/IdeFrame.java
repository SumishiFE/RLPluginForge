package rlpluginforge;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;
import java.util.stream.Stream;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JSplitPane;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.Timer;

final class IdeFrame extends JFrame
{
	private static final String LAST_PROJECT = "lastProject";
	private static final String RECENT = "recentProjects";
	private static final String WELCOMED = "welcomed";

	private final Preferences prefs = Preferences.userNodeForPackage(IdeFrame.class);
	private final JavaLanguageService language = new JavaLanguageService();
	private final EditorTabs editors = new EditorTabs(language);
	private final ProjectTree tree = new ProjectTree(editors::open);
	private final ConsolePanel console = new ConsolePanel(editors::openAt);
	private final IdBrowser ids = new IdBrowser(editors::insertId);
	private final AgentPanel agents;
	private final GitPanel git;
	private final ProblemsPanel problems;
	private final SubmissionPanel submission;
	private final CardLayout bottomCards = new CardLayout();
	private final JPanel bottom = new JPanel(bottomCards);
	private final JToggleButton problemsToggle = stripeButton(Icons.PROBLEMS, "Problems", false);
	private final JButton branchButton = Header.button("", Icons.BRANCH, "Git branches");
	private final JToggleButton gitToggle = stripeButton(Icons.COMMIT, "Commit (Git)", false);
	private final CardLayout leftCards = new CardLayout();
	private final JPanel left = new JPanel(leftCards);

	private final JButton projectButton = Header.button("Open project", Icons.FOLDER, "Switch project");
	private final JButton runButton = Header.button("", Icons.RUN, "Run RuneLite (F5)");
	private final JButton buildButton = Header.button("", Icons.BUILD, "Build and test");
	private final JButton stopButton = Header.button("", Icons.STOP, "Stop");
	private final JButton reloadButton = Header.button("", Icons.RELOAD,
		"Reload the plugin in the running client (Ctrl+F10)");
	private final LiveReload liveReload = new LiveReload(console);
	private final JLabel breadcrumbs = Style.styled(new JLabel(" "), "foreground: $RLPF.muted");
	private final JLabel problemStatus = new JLabel(" ");
	private final JLabel caretStatus = Style.styled(new JLabel(" "), "foreground: $RLPF.muted");
	private final JLabel javaStatus = Style.styled(new JLabel(" "), "foreground: $RLPF.muted");

	private final CardLayout rightCards = new CardLayout();
	private final JPanel right = new JPanel(rightCards);
	private final JPanel projectPane;
	private final JPanel consolePane;
	private final JPanel rightPane;
	private final JSplitPane main;
	private final JSplitPane centre;
	private final JSplitPane rightSplit;
	private final JToggleButton projectToggle = stripeButton(Icons.PROJECT, "Project", true);
	private final JToggleButton consoleToggle = stripeButton(Icons.CONSOLE, "Run", false);
	private final JToggleButton idsToggle = stripeButton(Icons.IDS, "RuneLite IDs", false);
	private final JToggleButton agentToggle = stripeButton(Icons.AGENT, "Agents", false);
	private final JToggleButton hubToggle = stripeButton(Icons.CHECKLIST, "Plugin Hub check", false);

	/** Last seen times of the Java sources, to spot changes made outside the IDE */
	private final Map<Path, Long> sources = new HashMap<>();
	private File project;
	private ThemeDialog appearance;
	private int polls;
	private SearchDialog search;

	IdeFrame()
	{
		super("RLPluginForge");
		setSize(1440, 880);
		setLocationRelativeTo(null);
		setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
		getRootPane().putClientProperty("JRootPane.titleBarShowTitle", false);
		agents = new AgentPanel(() -> project,
			new IdeTools(() -> project, editors, language, console, ids::index, liveReload::run).tools());

		git = new GitPanel(() -> project, editors::saveAll, editors::showText, this::onBranch,
			this::cloneRepository, this::chooseProject);
		submission = new SubmissionPanel(() -> project, editors::saveAll, editors::openAt);
		problems = new ProblemsPanel(language, () -> project, editors::openMatch);
		tree.setActions(new FileActions(this, () -> project, editors, language, this::filesChanged));
		setJMenuBar(header());

		left.add(titled("Project", tree, () -> showLeft(null)), "project");
		left.add(titled("Commit", git, () -> showLeft(null)), "git");
		projectPane = Style.island(left);
		bottom.add(titled("Run", console, () -> showBottom(null)), "run");
		bottom.add(titled("Problems", problems, () -> showBottom(null)), "problems");
		consolePane = Style.island(bottom);
		right.add(titled("RuneLite IDs", ids, () -> showRight(null)), "ids");
		right.add(titled("Agents", agents, () -> showRight(null)), "agents");
		right.add(titled("Plugin Hub check", submission, () -> showRight(null)), "hub");
		rightPane = Style.island(right);
		rightPane.setPreferredSize(new Dimension(400, 0));
		rightPane.setVisible(false);
		consolePane.setVisible(false);

		centre = split(JSplitPane.VERTICAL_SPLIT, Style.island(editors), consolePane);
		centre.setResizeWeight(0.7);
		rightSplit = split(JSplitPane.HORIZONTAL_SPLIT, centre, rightPane);
		rightSplit.setResizeWeight(1);
		main = split(JSplitPane.HORIZONTAL_SPLIT, projectPane, rightSplit);
		main.setDividerLocation(280);

		projectToggle.addActionListener(e -> showLeft(projectToggle.isSelected() ? "project" : null));
		gitToggle.addActionListener(e -> showLeft(gitToggle.isSelected() ? "git" : null));
		consoleToggle.addActionListener(e -> showBottom(consoleToggle.isSelected() ? "run" : null));
		problemsToggle.addActionListener(e -> showBottom(problemsToggle.isSelected() ? "problems" : null));
		idsToggle.addActionListener(e -> showRight(idsToggle.isSelected() ? "ids" : null));
		agentToggle.addActionListener(e -> showRight(agentToggle.isSelected() ? "agents" : null));
		hubToggle.addActionListener(e -> showRight(hubToggle.isSelected() ? "hub" : null));

		JPanel leftStripe = stripe();
		leftStripe.add(projectToggle);
		leftStripe.add(Box.createVerticalStrut(6));
		leftStripe.add(gitToggle);
		leftStripe.add(Box.createVerticalGlue());
		leftStripe.add(problemsToggle);
		leftStripe.add(Box.createVerticalStrut(6));
		leftStripe.add(consoleToggle);
		JPanel rightStripe = stripe();
		rightStripe.add(idsToggle);
		rightStripe.add(Box.createVerticalStrut(6));
		rightStripe.add(agentToggle);
		rightStripe.add(Box.createVerticalStrut(6));
		rightStripe.add(hubToggle);

		add(leftStripe, BorderLayout.WEST);
		add(main, BorderLayout.CENTER);
		add(rightStripe, BorderLayout.EAST);
		add(statusBar(), BorderLayout.SOUTH);
		Style.styled((JComponent) getContentPane(), "background: $RLPF.window");

		shortcut(KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK), "save", editors::saveCurrent);
		shortcut(KeyStroke.getKeyStroke(KeyEvent.VK_W, InputEvent.CTRL_DOWN_MASK), "close", editors::closeCurrent);
		shortcut(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "run", () -> gradle("run"));
		shortcut(KeyStroke.getKeyStroke(KeyEvent.VK_F10, InputEvent.CTRL_DOWN_MASK), "reload", this::reload);
		shortcut(KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK), "find", editors::find);
		shortcut(KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK),
			"findInFiles", this::findInFiles);

		language.onStatus(message ->
		{
			javaStatus.setText(message);
			// Problems with the server shouldn't be easy to miss
			boolean failed = message.contains("off:") || message.contains("stopped") || message.contains("failed");
			Style.styled(javaStatus, failed ? "foreground: $RLPF.error" : "foreground: $RLPF.muted");
		});
		language.onDiagnostics(this::updateStatus);
		editors.onCaretChange(this::updateStatus);
		console.onStateChange(() ->
		{
			if (console.isRunning())
			{
				showBottom("run");
			}
			updateButtons();
		});
		Style.onChange(() ->
		{
			editors.restyle();
			console.restyle();
			updateStatus();
			repaint();
		});
		updateButtons();

		new Timer(1500, e -> pollDisk()).start();

		addWindowListener(new WindowAdapter()
		{
			@Override
			public void windowClosing(WindowEvent e)
			{
				exit();
			}
		});

		if (!prefs.getBoolean(WELCOMED, false))
		{
			showWelcome();
		}
	}

	private void exit()
	{
		if (editors.confirmCloseAll())
		{
			console.stop();
			language.stop();
			agents.shutdown();
			dispose();
			System.exit(0);
		}
	}

	void showWelcome()
	{
		editors.showWelcome(() -> new WelcomePanel(this::chooseProject, this::cloneRepository, () -> showRight("agents"),
			this::showAppearance));
		prefs.putBoolean(WELCOMED, true);
	}

	private void showAppearance()
	{
		if (appearance == null || !appearance.isDisplayable())
		{
			appearance = new ThemeDialog(this);
		}
		appearance.setVisible(true);
	}

	private void findInFiles()
	{
		if (search == null)
		{
			search = new SearchDialog(this, () -> project, editors::unsavedText, editors::openMatch);
		}
		search.open(editors.selectedText());
	}

	private void cloneRepository()
	{
		new CloneDialog(this, this::openProject).setVisible(true);
	}

	/** The title bar: main menu, project switcher and run controls */
	private JMenuBar header()
	{
		JMenuBar bar = new JMenuBar();
		bar.setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));

		JMenu menu = new JMenu();
		menu.setIcon(Icons.MENU);
		menu.setToolTipText("Main menu");
		JMenu file = new JMenu("File");
		file.add(item("Open Project...", Icons.FOLDER, this::chooseProject));
		file.add(item("Clone Repository...", Icons.BRANCH, this::cloneRepository));
		file.add(item("Save All", Icons.SAVE, editors::saveAll));
		file.addSeparator();
		file.add(item("Exit", null, this::exit));
		JMenu edit = new JMenu("Edit");
		edit.add(item("Find...  (Ctrl+F)", null, editors::find));
		edit.add(item("Find in Files...  (Ctrl+Shift+F)", null, this::findInFiles));
		JMenu run = new JMenu("Run");
		run.add(item("Run RuneLite  (F5)", Icons.RUN, () -> gradle("run")));
		run.add(item("Reload Plugin  (Ctrl+F10)", Icons.RELOAD, this::reload));
		run.add(item("Build and Test", Icons.BUILD, () -> gradle("build")));
		run.add(item("Stop", Icons.STOP, console::stop));
		JMenu tools = new JMenu("Tools");
		tools.add(item("Plugin Hub Check...", Icons.CHECKLIST, () ->
		{
			showRight("hub");
			submission.check(false);
		}));
		tools.add(item("Problems", Icons.PROBLEMS, () -> showBottom("problems")));
		tools.add(item("Git", Icons.COMMIT, () -> showLeft("git")));
		tools.add(item("RuneLite IDs", Icons.IDS, () -> showRight("ids")));
		tools.add(item("Agents...", Icons.AGENT, () -> showRight("agents")));
		tools.add(item("Appearance...", Icons.GEAR, this::showAppearance));
		tools.add(item("Restart Java Language Server", null, this::restartJava));
		JMenu help = new JMenu("Help");
		help.add(item("Welcome", null, this::showWelcome));
		menu.add(file);
		menu.add(edit);
		menu.add(run);
		menu.add(tools);
		menu.add(help);

		projectButton.addActionListener(e -> projectMenu().show(projectButton, 0, projectButton.getHeight()));
		runButton.addActionListener(e -> gradle("run"));
		buildButton.addActionListener(e -> gradle("build"));
		stopButton.addActionListener(e -> console.stop());
		reloadButton.addActionListener(e -> reload());
		JButton gear = Header.button("", Icons.GEAR, "Appearance");
		gear.addActionListener(e -> showAppearance());
		JLabel configuration = new JLabel("RuneLite", Icons.IDS_PLAIN, JLabel.LEFT);
		configuration.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 10));

		bar.add(menu);
		bar.add(Box.createHorizontalStrut(8));
		bar.add(projectButton);
		branchButton.setVisible(false);
		branchButton.addActionListener(e -> git.showBranches(branchButton));
		bar.add(branchButton);
		bar.add(Box.createHorizontalGlue());
		bar.add(configuration);
		bar.add(runButton);
		bar.add(reloadButton);
		bar.add(buildButton);
		bar.add(stopButton);
		bar.add(Box.createHorizontalStrut(14));
		bar.add(gear);
		bar.add(Box.createHorizontalStrut(14));
		return bar;
	}

	private JPopupMenu projectMenu()
	{
		JPopupMenu popup = new JPopupMenu();
		popup.add(item("Open...", Icons.FOLDER, this::chooseProject));
		popup.add(item("Clone Repository...", Icons.BRANCH, this::cloneRepository));
		List<String> recent = recent();
		if (!recent.isEmpty())
		{
			popup.addSeparator();
			for (String path : recent)
			{
				File dir = new File(path);
				popup.add(item("<html>" + dir.getName() + "<br><font color=gray>" + path + "</font></html>",
					Header.badge(dir.getName()), () -> openProject(dir)));
			}
		}
		return popup;
	}

	private List<String> recent()
	{
		List<String> list = new ArrayList<>(Arrays.asList(prefs.get(RECENT, "").split("\n")));
		list.removeIf(p -> p.isEmpty() || !new File(p).isDirectory());
		return list;
	}

	private static JMenuItem item(String label, Icon icon, Runnable action)
	{
		JMenuItem item = new JMenuItem(label, icon);
		item.addActionListener(e -> action.run());
		return item;
	}

	private static JSplitPane split(int orientation, JComponent first, JComponent second)
	{
		JSplitPane split = new JSplitPane(orientation, first, second);
		split.setBorder(null);
		split.setContinuousLayout(true);
		return split;
	}

	/** A tool window's heading, with a button to hide it */
	private static JPanel titled(String title, JComponent content, Runnable hide)
	{
		JPanel header = new JPanel(new BorderLayout());
		header.setBorder(BorderFactory.createEmptyBorder(2, 8, 4, 2));
		header.add(Style.styled(new JLabel(title), "font: bold"), BorderLayout.WEST);
		JButton close = Header.button("", Icons.HIDE, "Hide");
		close.addActionListener(e -> hide.run());
		header.add(close, BorderLayout.EAST);
		JPanel panel = new JPanel(new BorderLayout());
		panel.add(header, BorderLayout.NORTH);
		panel.add(content, BorderLayout.CENTER);
		return panel;
	}

	/** The narrow strips of tool window buttons down each side */
	private static JPanel stripe()
	{
		JPanel stripe = new JPanel();
		stripe.setLayout(new BoxLayout(stripe, BoxLayout.Y_AXIS));
		stripe.setBorder(BorderFactory.createEmptyBorder(4, 6, 8, 6));
		return Style.styled(stripe, "background: $RLPF.window");
	}

	private static JToggleButton stripeButton(Icon icon, String tip, boolean selected)
	{
		JToggleButton button = new JToggleButton(icon, selected);
		button.putClientProperty("JButton.buttonType", "toolBarButton");
		Style.styled(button, "toolbar.selectedBackground: $Component.accentColor");
		button.setToolTipText(tip);
		button.setFocusable(false);
		Dimension size = new Dimension(32, 32);
		button.setPreferredSize(size);
		button.setMaximumSize(size);
		return button;
	}

	private JPanel statusBar()
	{
		JPanel bar = new JPanel(new BorderLayout(18, 0));
		bar.setBorder(Style.topLine(3));
		Style.styled(bar, "background: $RLPF.window");
		problemStatus.setMinimumSize(new Dimension(0, 0));
		problemStatus.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		problemStatus.setToolTipText("Show all problems");
		problemStatus.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				showBottom("problems");
			}
		});
		JPanel end = new JPanel(new FlowLayout(FlowLayout.RIGHT, 18, 0));
		end.setOpaque(false);
		end.add(caretStatus);
		end.add(javaStatus);
		bar.add(breadcrumbs, BorderLayout.WEST);
		bar.add(problemStatus, BorderLayout.CENTER);
		bar.add(end, BorderLayout.EAST);
		return bar;
	}

	/** @param card "project", "git" or null to hide the left side */
	private void showLeft(String card)
	{
		projectToggle.setSelected("project".equals(card));
		gitToggle.setSelected("git".equals(card));
		boolean wasHidden = !projectPane.isVisible();
		projectPane.setVisible(card != null);
		if (card != null)
		{
			leftCards.show(left, card);
			if (wasHidden)
			{
				main.setDividerLocation(card.equals("git") ? 360 : 280);
			}
			else if (card.equals("git") && main.getDividerLocation() < 360)
			{
				main.setDividerLocation(360);
			}
			if (card.equals("git"))
			{
				git.refresh();
			}
		}
		main.revalidate();
	}

	private void onBranch(String branch)
	{
		branchButton.setVisible(branch != null);
		branchButton.setText(branch == null ? "" : branch);
	}

	/** @param card "run", "problems" or null to hide the bottom */
	private void showBottom(String card)
	{
		consoleToggle.setSelected("run".equals(card));
		problemsToggle.setSelected("problems".equals(card));
		boolean wasHidden = !consolePane.isVisible();
		consolePane.setVisible(card != null);
		centre.revalidate();
		if (card != null)
		{
			bottomCards.show(bottom, card);
			if (wasHidden)
			{
				centre.setDividerLocation(Math.max(200, (int) (centre.getHeight() * 0.65)));
			}
		}
	}

	private void showRight(String card)
	{
		idsToggle.setSelected("ids".equals(card));
		agentToggle.setSelected("agents".equals(card));
		hubToggle.setSelected("hub".equals(card));
		boolean wasHidden = !rightPane.isVisible();
		rightPane.setVisible(card != null);
		rightSplit.revalidate();
		if (card != null)
		{
			rightCards.show(right, card);
			if (wasHidden)
			{
				rightSplit.setDividerLocation(Math.max(300, rightSplit.getWidth() - 400));
			}
		}
	}

	private void updateStatus()
	{
		EditorTabs.Editor editor = editors.current();
		caretStatus.setText(editor == null ? " "
			: (editor.text.getCaretLineNumber() + 1) + ":" + (editor.text.getCaretOffsetFromLineStart() + 1)
				+ "    " + editor.lineEndingName() + "    UTF-8");
		breadcrumbs.setText(breadcrumbs(editor));
		String problem = editors.problemAtCaret();
		String summary = problems.summary();
		problemStatus.setText(problem != null ? problem : summary.isEmpty() ? " " : summary);
		boolean error = problem != null || summary.contains("error");
		Style.styled(problemStatus, error ? "foreground: $RLPF.error" : "foreground: $RLPF.muted");
	}

	private String breadcrumbs(EditorTabs.Editor editor)
	{
		if (project == null)
		{
			return " ";
		}
		if (editor == null || editor.file == null)
		{
			return project.getName();
		}
		Path root = project.toPath().toAbsolutePath();
		Path file = editor.file.toPath().toAbsolutePath();
		String path = file.startsWith(root) ? root.relativize(file).toString() : file.toString();
		return project.getName() + "  ›  " + path.replace(File.separator, "  ›  ");
	}

	void openLastProject()
	{
		String path = prefs.get(LAST_PROJECT, null);
		if (path != null && new File(path).isDirectory())
		{
			openProject(new File(path));
		}
	}

	void openProject(File dir)
	{
		if (!dir.isDirectory())
		{
			JOptionPane.showMessageDialog(this, "Not a folder: " + dir);
			return;
		}
		if (!editors.confirmCloseAll())
		{
			return;
		}
		editors.closeFiles();
		console.stop();
		project = dir.getAbsoluteFile();
		submission.reset();
		tree.setRoot(project);
		prefs.put(LAST_PROJECT, project.getPath());
		List<String> recent = recent();
		recent.remove(project.getPath());
		recent.add(0, project.getPath());
		prefs.put(RECENT, String.join("\n", recent.subList(0, Math.min(6, recent.size()))));
		setTitle("RLPluginForge - " + project.getName());
		projectButton.setText(project.getName());
		projectButton.setIcon(Header.badge(project.getName()));
		sources.clear();
		sources.putAll(scan());
		updateButtons();
		updateStatus();
		restartJava();
		git.refresh();
	}

	private void restartJava()
	{
		if (project == null)
		{
			return;
		}
		language.start(project);
		editors.editors().stream().filter(e -> e.file != null && e.name.endsWith(".java"))
			.forEach(e -> language.open(e.file, e.text.getText()));
	}

	private Map<Path, Long> scan()
	{
		Map<Path, Long> found = new HashMap<>();
		Path src = project.toPath().resolve("src");
		if (Files.isDirectory(src))
		{
			try (Stream<Path> files = Files.walk(src))
			{
				files.filter(p -> p.toString().endsWith(".java"))
					.forEach(p -> found.put(p.toAbsolutePath().normalize(), p.toFile().lastModified()));
			}
			catch (IOException | java.io.UncheckedIOException e)
			{
				return new HashMap<>(sources);
			}
		}
		return found;
	}

	/** After a change made in the project tree */
	private void filesChanged(File select)
	{
		pollDisk();
		tree.setRoot(project);
		tree.reveal(select);
		git.refresh();
	}

	private void pollDisk()
	{
		if (project == null)
		{
			return;
		}
		editors.reloadChanged();
		// Keep the list of changes current while it's on screen
		if (git.isShowing() && ++polls % 4 == 0)
		{
			git.refresh();
		}
		Map<Path, Long> now = scan();
		Map<Path, Integer> changes = new HashMap<>();
		now.forEach((path, time) ->
		{
			Long before = sources.get(path);
			if (!time.equals(before))
			{
				changes.put(path, before == null ? 1 : 2);
			}
		});
		sources.keySet().stream().filter(p -> !now.containsKey(p)).forEach(p -> changes.put(p, 3));
		if (!changes.isEmpty())
		{
			language.filesChanged(changes);
			sources.clear();
			sources.putAll(now);
			if (changes.containsValue(1) || changes.containsValue(3))
			{
				tree.setRoot(project);
			}
		}
	}

	private void chooseProject()
	{
		File chosen = FolderPicker.choose(this, project);
		if (chosen != null)
		{
			openProject(chosen);
		}
	}

	private void gradle(String task)
	{
		if (project == null || console.isRunning() || !editors.saveAll())
		{
			return;
		}
		showBottom("run");
		if (task.equals("run"))
		{
			liveReload.run(project);
		}
		else
		{
			console.start(project, task);
		}
	}

	private void reload()
	{
		if (project == null || !"run".equals(console.runningTask()))
		{
			return;
		}
		if (editors.saveAll())
		{
			showBottom("run");
			liveReload.reload(project);
		}
	}

	private void updateButtons()
	{
		boolean idle = project != null && !console.isRunning();
		runButton.setEnabled(idle);
		buildButton.setEnabled(idle);
		stopButton.setEnabled(console.isRunning());
		reloadButton.setEnabled("run".equals(console.runningTask()));
	}

	private void shortcut(KeyStroke key, String name, Runnable action)
	{
		getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(key, name);
		getRootPane().getActionMap().put(name, new AbstractAction()
		{
			@Override
			public void actionPerformed(ActionEvent e)
			{
				action.run();
			}
		});
	}
}
