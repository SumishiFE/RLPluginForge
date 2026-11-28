package rlpluginforge;

import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.AbstractTableModel;

final class IdBrowser extends JPanel
{
	private static final int LIMIT = 500;
	private static final String ALL = "All types";

	private final JTextField query = new JTextField();
	private final JComboBox<String> type = new JComboBox<>(new String[]{ALL});
	private final JLabel status = new JLabel("Loading IDs...");
	private List<IdIndex.Entry> results = new ArrayList<>();
	private IdIndex index;

	private final AbstractTableModel model = new AbstractTableModel()
	{
		private final String[] columns = {"Name", "ID", "Constant"};

		@Override
		public int getRowCount()
		{
			return results.size();
		}

		@Override
		public int getColumnCount()
		{
			return columns.length;
		}

		@Override
		public String getColumnName(int column)
		{
			return columns[column];
		}

		@Override
		public Object getValueAt(int row, int column)
		{
			IdIndex.Entry e = results.get(row);
			return column == 0 ? e.label : column == 1 ? Integer.toString(e.value) : e.reference;
		}
	};

	IdBrowser(Consumer<IdIndex.Entry> insert)
	{
		super(new BorderLayout(0, 4));
		setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));

		query.putClientProperty("JTextField.placeholderText", "Search by name or ID, eg dragon warhammer");
		JPanel top = new JPanel(new GridLayout(0, 1, 0, 4));
		top.add(new JLabel("Double click to insert"));
		top.add(query);
		top.add(type);
		add(top, BorderLayout.NORTH);

		JTable table = new JTable(model);
		table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
		table.getColumnModel().getColumn(0).setPreferredWidth(140);
		table.getColumnModel().getColumn(1).setPreferredWidth(60);
		table.getColumnModel().getColumn(2).setPreferredWidth(220);
		table.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				int row = table.rowAtPoint(e.getPoint());
				if (e.getClickCount() == 2 && row >= 0)
				{
					insert.accept(results.get(row));
				}
			}
		});
		add(new JScrollPane(table), BorderLayout.CENTER);
		add(status, BorderLayout.SOUTH);

		// Wait for typing to pause, there are a lot of constants to search
		Timer debounce = new Timer(200, e -> search());
		debounce.setRepeats(false);
		query.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				debounce.restart();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				debounce.restart();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
			}
		});
		type.addActionListener(e -> search());

		load();
	}

	IdIndex index()
	{
		return index;
	}

	private void load()
	{
		new SwingWorker<IdIndex, Void>()
		{
			@Override
			protected IdIndex doInBackground() throws Exception
			{
				File jar = IdIndex.findSourcesJar();
				return jar == null ? null : IdIndex.load(jar);
			}

			@Override
			protected void done()
			{
				try
				{
					index = get();
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
					return;
				}
				catch (ExecutionException e)
				{
					status.setText("Couldn't read IDs: " + e.getCause().getMessage());
					return;
				}
				if (index == null)
				{
					status.setText("No runelite-api sources jar in the Gradle cache");
					return;
				}
				index.entries.stream().map(e -> e.type).distinct().sorted().forEach(type::addItem);
				status.setText(String.format("%,d constants loaded", index.entries.size()));
				search();
			}
		}.execute();
	}

	private void search()
	{
		if (index == null)
		{
			return;
		}
		String selected = (String) type.getSelectedItem();
		results = index.search(query.getText(), ALL.equals(selected) ? null : selected, LIMIT);
		model.fireTableDataChanged();
		if (!query.getText().trim().isEmpty())
		{
			status.setText(results.size() == LIMIT ? "First " + LIMIT + " matches" : results.size() + " matches");
		}
	}
}
