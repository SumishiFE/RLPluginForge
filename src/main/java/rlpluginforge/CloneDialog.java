package rlpluginforge;

import java.awt.BorderLayout;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridLayout;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.prefs.Preferences;
import java.util.regex.Pattern;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** Downloads an existing repository into a new folder and opens it. */
final class CloneDialog extends JDialog
{
	private static final String PARENT = "cloneInto";
	// Web and SSH addresses only. Others, such as ext::, can run programs.
	private static final Pattern ADDRESS = Pattern.compile("(https://|ssh://|[\\w.-]+@[\\w.-]+:)[^\\s]+");

	private final Preferences prefs = Preferences.userNodeForPackage(CloneDialog.class);
	private final JTextField address = new JTextField(40);
	private final JTextField parent = new JTextField(32);
	private final JTextField name = new JTextField(40);
	private final JLabel status = new JLabel(" ");
	private final JButton clone = new JButton("Clone");
	private boolean nameTyped;
	private boolean settingName;

	CloneDialog(Frame owner, Consumer<File> opener)
	{
		super(owner, "Clone Repository", false);
		setDefaultCloseOperation(DISPOSE_ON_CLOSE);
		parent.setText(prefs.get(PARENT, new File(System.getProperty("user.home"), "RuneLitePlugins").getPath()));
		address.putClientProperty("JTextField.placeholderText", "https://github.com/you/your-plugin.git");

		JButton browse = new JButton("Browse...");
		browse.addActionListener(e ->
		{
			File start = new File(parent.getText());
			File chosen = FolderPicker.choose(owner, start.isDirectory() ? start : null);
			if (chosen != null)
			{
				parent.setText(chosen.getPath());
			}
		});
		JPanel parentRow = new JPanel(new BorderLayout(6, 0));
		parentRow.add(parent, BorderLayout.CENTER);
		parentRow.add(browse, BorderLayout.EAST);

		JPanel form = new JPanel(new GridLayout(0, 1, 0, 4));
		form.add(new JLabel("Repository address"));
		form.add(address);
		form.add(new JLabel("Put it inside"));
		form.add(parentRow);
		form.add(new JLabel("New folder name"));
		form.add(name);
		form.add(status);

		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
		JButton cancel = new JButton("Cancel");
		cancel.addActionListener(e -> dispose());
		clone.addActionListener(e -> start(opener));
		buttons.add(cancel);
		buttons.add(clone);

		JPanel content = new JPanel(new BorderLayout(0, 10));
		content.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
		content.add(form, BorderLayout.CENTER);
		content.add(buttons, BorderLayout.SOUTH);
		setContentPane(content);
		getRootPane().setDefaultButton(clone);

		// Suggest a folder name from the address until the user types their own
		onChange(address, () ->
		{
			if (!nameTyped)
			{
				settingName = true;
				name.setText(folderName(address.getText()));
				settingName = false;
			}
		});
		onChange(name, () -> nameTyped |= !settingName);

		pack();
		setLocationRelativeTo(owner);
	}

	private void start(Consumer<File> opener)
	{
		String url = address.getText().trim();
		String folder = name.getText().trim();
		File into = new File(parent.getText().trim());
		if (Git.executable() == null)
		{
			status.setText("Install Git first: https://git-scm.com/downloads");
			return;
		}
		if (!validAddress(url))
		{
			status.setText("Enter an address starting https://, ssh:// or git@");
			return;
		}
		File destination = new File(into, folder);
		String[] contents = destination.list();
		if (!validName(folder) || !into.isAbsolute() || destination.isFile() || contents != null && contents.length > 0)
		{
			status.setText("Choose a new or empty folder.");
			return;
		}

		clone.setEnabled(false);
		status.setText("Cloning... a sign-in window may open for private repositories.");
		setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
		new SwingWorker<Git.Result, Void>()
		{
			@Override
			protected Git.Result doInBackground() throws Exception
			{
				if (!into.isDirectory() && !into.mkdirs())
				{
					throw new IOException("Can't create " + into);
				}
				return Git.run(into, "clone", "--", url, destination.getAbsolutePath());
			}

			@Override
			protected void done()
			{
				clone.setEnabled(true);
				setCursor(Cursor.getDefaultCursor());
				try
				{
					Git.Result result = get();
					if (!result.ok())
					{
						fail(result.output);
						return;
					}
					prefs.put(PARENT, into.getPath());
					// Closed early: the files are there, but don't switch projects unasked
					if (isDisplayable())
					{
						dispose();
						opener.accept(destination);
					}
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
				}
				catch (ExecutionException e)
				{
					fail(String.valueOf(e.getCause().getMessage()));
				}
			}
		}.execute();
	}

	private void fail(String message)
	{
		status.setText("<html><div style='width:420px'>"
			+ message.trim().replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>") + "</div></html>");
		pack();
	}

	static boolean validAddress(String url)
	{
		return ADDRESS.matcher(url).matches() && !url.contains("::");
	}

	static boolean validName(String folder)
	{
		return !folder.isEmpty() && !folder.startsWith("-") && !folder.equals(".") && !folder.equals("..")
			&& !folder.matches(".*[\\\\/:*?\"<>|].*");
	}

	/** The last part of the address, without .git */
	static String folderName(String url)
	{
		return url.trim().replaceAll("/+$", "").replaceAll("\\.git$", "").replaceAll(".*[/:]", "");
	}

	private static void onChange(JTextField field, Runnable action)
	{
		field.getDocument().addDocumentListener(new DocumentListener()
		{
			@Override
			public void insertUpdate(DocumentEvent e)
			{
				action.run();
			}

			@Override
			public void removeUpdate(DocumentEvent e)
			{
				action.run();
			}

			@Override
			public void changedUpdate(DocumentEvent e)
			{
			}
		});
	}
}
