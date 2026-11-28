package rlpluginforge;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;

/** Ctrl+Shift+F: search every file in the project. */
final class SearchDialog extends JDialog
{
	private static final int LIMIT = 500;

	private final Supplier<File> project;
	private final Supplier<Map<Path, String>> unsaved;
	private final Consumer<ProjectSearch.Hit> opener;
	private final JTextField query = new JTextField();
	private final JCheckBox matchCase = new JCheckBox("Match case");
	private final JCheckBox regex = new JCheckBox("Regex");
	private final JLabel status = new JLabel(" ");
	private final Timer delay = new Timer(200, e -> search());
	private List<ProjectSearch.Hit> hits = new ArrayList<>();
	private SwingWorker<List<ProjectSearch.Hit>, Void> worker;

	private final AbstractTableModel model = new AbstractTableModel()
	{
		@Override
		public int getRowCount()
		{
			return hits.size();
		}

		@Override
		public int getColumnCount()
		{
			return 2;
		}

		@Override
		public String getColumnName(int column)
		{
			return column == 0 ? "Line" : "File";
		}

		@Override
		public Object getValueAt(int row, int column)
		{
			ProjectSearch.Hit hit = hits.get(row);
			return column == 0 ? hit.text : hit.file.getFileName() + ":" + hit.line;
		}
	};
	private final JTable table = new JTable(model);

	SearchDialog(Window owner, Supplier<File> project, Supplier<Map<Path, String>> unsaved,
		Consumer<ProjectSearch.Hit> opener)
	{
		super(owner, "Find in Files", ModalityType.MODELESS);
		this.project = project;
		this.unsaved = unsaved;
		this.opener = opener;
		delay.setRepeats(false);
		query.putClientProperty("JTextField.placeholderText", "Search the whole project");

		JPanel options = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
		options.add(matchCase);
		options.add(regex);
		options.add(status);
		JPanel top = new JPanel(new BorderLayout(0, 6));
		top.add(query, BorderLayout.NORTH);
		top.add(options, BorderLayout.SOUTH);

		table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		table.setShowGrid(false);
		table.setFont(Style.codeFont().deriveFont(13f));
		table.getColumnModel().getColumn(0).setPreferredWidth(540);
		table.getColumnModel().getColumn(1).setPreferredWidth(220);

		JPanel content = new JPanel(new BorderLayout(0, 8));
		content.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		content.add(top, BorderLayout.NORTH);
		content.add(new JScrollPane(table), BorderLayout.CENTER);
		content.add(Style.styled(new JLabel("Enter or double click opens a result. Esc closes."),
			"foreground: $RLPF.muted"), BorderLayout.SOUTH);
		setContentPane(content);

		query.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				delay.restart();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				delay.restart();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
			}
		});
		matchCase.addActionListener(e -> search());
		regex.addActionListener(e -> search());
		table.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				if (e.getClickCount() == 2)
				{
					openSelected();
				}
			}
		});

		key(query, KeyEvent.VK_DOWN, "down", () -> move(1));
		key(query, KeyEvent.VK_UP, "up", () -> move(-1));
		key(query, KeyEvent.VK_ENTER, "open", this::openSelected);
		key(table, KeyEvent.VK_ENTER, "open", this::openSelected);
		getRootPane().registerKeyboardAction(e -> setVisible(false), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
			JComponent.WHEN_IN_FOCUSED_WINDOW);

		setSize(820, 520);
		setLocationRelativeTo(owner);
	}

	void open(String selected)
	{
		if (selected != null && selected.indexOf('\n') < 0)
		{
			query.setText(selected);
		}
		setVisible(true);
		query.selectAll();
		query.requestFocusInWindow();
		search();
	}

	private void search()
	{
		delay.stop();
		if (worker != null)
		{
			worker.cancel(false);
		}
		File root = project.get();
		if (root == null || query.getText().isEmpty())
		{
			show(new ArrayList<>());
			status.setText(root == null ? "Open a project first" : " ");
			return;
		}
		Pattern pattern;
		try
		{
			pattern = ProjectSearch.pattern(query.getText(), matchCase.isSelected(), regex.isSelected());
		}
		catch (PatternSyntaxException e)
		{
			show(new ArrayList<>());
			status.setText("Invalid pattern");
			return;
		}
		Map<Path, String> editing = unsaved.get();
		worker = new SwingWorker<List<ProjectSearch.Hit>, Void>()
		{
			@Override
			protected List<ProjectSearch.Hit> doInBackground() throws Exception
			{
				return ProjectSearch.search(root, pattern, editing, LIMIT, this::isCancelled);
			}

			@Override
			protected void done()
			{
				if (isCancelled() || worker != this)
				{
					return;
				}
				try
				{
					List<ProjectSearch.Hit> found = get();
					SearchDialog.this.show(found);
					status.setText(found.size() == LIMIT ? "First " + LIMIT + " matching lines"
						: found.size() + " matching lines");
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
				}
				catch (ExecutionException e)
				{
					status.setText("Search failed: " + e.getCause().getMessage());
				}
			}
		};
		worker.execute();
	}

	private void show(List<ProjectSearch.Hit> found)
	{
		hits = found;
		model.fireTableDataChanged();
		if (!hits.isEmpty())
		{
			table.setRowSelectionInterval(0, 0);
		}
	}

	private void move(int by)
	{
		if (!hits.isEmpty())
		{
			int row = Math.floorMod(table.getSelectedRow() + by, hits.size());
			table.setRowSelectionInterval(row, row);
			table.scrollRectToVisible(table.getCellRect(row, 0, true));
		}
	}

	private void openSelected()
	{
		int row = table.getSelectedRow();
		if (row >= 0)
		{
			setVisible(false);
			opener.accept(hits.get(row));
		}
	}

	private static void key(JComponent component, int code, String name, Runnable action)
	{
		component.getInputMap().put(KeyStroke.getKeyStroke(code, 0), name);
		component.getActionMap().put(name, new AbstractAction()
		{
			@Override
			public void actionPerformed(ActionEvent e)
			{
				action.run();
			}
		});
	}
}
