package rlpluginforge;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.swing.AbstractAction;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;

/** Every error and warning in the project. Click one to go to it. */
final class ProblemsPanel extends JPanel
{
	private static final class Problem
	{
		final Path file;
		final JavaLanguageService.Diagnostic diagnostic;

		Problem(Path file, JavaLanguageService.Diagnostic diagnostic)
		{
			this.file = file;
			this.diagnostic = diagnostic;
		}
	}

	private final JavaLanguageService language;
	private final Supplier<File> project;
	private final List<Problem> problems = new ArrayList<>();
	private final JLabel empty = Style.styled(new JLabel(" "), "foreground: $RLPF.muted");

	private final AbstractTableModel model = new AbstractTableModel()
	{
		@Override
		public int getRowCount()
		{
			return problems.size();
		}

		@Override
		public int getColumnCount()
		{
			return 3;
		}

		@Override
		public String getColumnName(int column)
		{
			return column == 0 ? "" : column == 1 ? "Problem" : "Where";
		}

		@Override
		public Object getValueAt(int row, int column)
		{
			Problem p = problems.get(row);
			if (column == 0)
			{
				return p.diagnostic.severity == 1 ? "Error" : "Warning";
			}
			if (column == 1)
			{
				return p.diagnostic.message;
			}
			return p.file.getFileName() + ":" + (p.diagnostic.line + 1);
		}
	};
	private final JTable table = new JTable(model);

	ProblemsPanel(JavaLanguageService language, Supplier<File> project, Consumer<ProjectSearch.Hit> opener)
	{
		super(new BorderLayout());
		this.language = language;
		this.project = project;

		table.setShowGrid(false);
		table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		table.getColumnModel().getColumn(0).setMaxWidth(80);
		table.getColumnModel().getColumn(0).setPreferredWidth(70);
		table.getColumnModel().getColumn(1).setPreferredWidth(600);
		table.getColumnModel().getColumn(2).setPreferredWidth(200);
		table.getColumnModel().getColumn(0).setCellRenderer(new DefaultTableCellRenderer()
		{
			@Override
			public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
				int row, int column)
			{
				super.getTableCellRendererComponent(t, value, selected, focus, row, column);
				setForeground("Error".equals(value) ? Style.ERROR : Style.WARNING);
				return this;
			}
		});
		table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer()
		{
			@Override
			public Component getTableCellRendererComponent(JTable t, Object value, boolean selected, boolean focus,
				int row, int column)
			{
				super.getTableCellRendererComponent(t, value, selected, focus, row, column);
				// Long messages are cut off in the row
				setToolTipText(String.valueOf(value));
				return this;
			}
		});

		Runnable open = () ->
		{
			int row = table.getSelectedRow();
			if (row >= 0)
			{
				Problem p = problems.get(row);
				JavaLanguageService.Diagnostic d = p.diagnostic;
				opener.accept(new ProjectSearch.Hit(p.file, d.line + 1, d.column,
					d.endLine == d.line ? d.endColumn - d.column : 0, d.message));
			}
		};
		table.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				if (table.rowAtPoint(e.getPoint()) >= 0)
				{
					open.run();
				}
			}
		});
		table.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open");
		table.getActionMap().put("open", new AbstractAction()
		{
			@Override
			public void actionPerformed(ActionEvent e)
			{
				open.run();
			}
		});

		add(empty, BorderLayout.NORTH);
		add(new JScrollPane(table), BorderLayout.CENTER);
		language.onDiagnostics(this::refresh);
		refresh();
	}

	/** Errors first, then by file and line */
	void refresh()
	{
		problems.clear();
		language.diagnostics().forEach((file, list) -> list.forEach(d -> problems.add(new Problem(file, d))));
		problems.sort(Comparator.<Problem>comparingInt(p -> p.diagnostic.severity)
			.thenComparing(p -> p.file.toString()).thenComparingInt(p -> p.diagnostic.line));
		model.fireTableDataChanged();
		empty.setText(!problems.isEmpty() ? " " : project.get() == null ? "  Open a project first."
			: language.isReady() ? "  No errors or warnings." : "  Waiting for the Java language server.");
		empty.setVisible(problems.isEmpty());
	}

	/** eg "2 errors, 1 warning", or an empty string */
	String summary()
	{
		long errors = problems.stream().filter(p -> p.diagnostic.severity == 1).count();
		long warnings = problems.size() - errors;
		String result = errors == 0 ? "" : errors + (errors == 1 ? " error" : " errors");
		if (warnings > 0)
		{
			result += (result.isEmpty() ? "" : ", ") + warnings + (warnings == 1 ? " warning" : " warnings");
		}
		return result;
	}
}
