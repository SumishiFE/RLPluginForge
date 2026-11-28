package rlpluginforge;

import java.awt.BorderLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;

/** Runs Gradle tasks and shows their output. Double click a compile error to jump to it. */
final class ConsolePanel extends JPanel
{
	private static final Pattern LOCATION = Pattern.compile("^(.+\\.java):(\\d+):");
	private static final int MAX_CHARS = 500_000;

	private final JTextArea output = new JTextArea();
	private Runnable stateListener = () -> {};
	private Process process;
	private String task;

	ConsolePanel(BiConsumer<File, Integer> jumpTo)
	{
		super(new BorderLayout());
		output.setEditable(false);
				restyle();
		output.setMargin(new java.awt.Insets(4, 8, 4, 8));
		add(new JScrollPane(output));

		output.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				if (e.getClickCount() != 2)
				{
					return;
				}
				try
				{
					int line = output.getLineOfOffset(output.viewToModel2D(e.getPoint()));
					int start = output.getLineStartOffset(line);
					String text = output.getText(start, output.getLineEndOffset(line) - start);
					Matcher m = LOCATION.matcher(text);
					if (m.find())
					{
						jumpTo.accept(new File(m.group(1)), Integer.parseInt(m.group(2)));
					}
				}
				catch (BadLocationException ignored)
				{
					// Clicked outside the text
				}
			}
		});
	}

	void restyle()
	{
		output.setFont(Style.codeFont().deriveFont(Style.codeSize() - 1f));
		output.setBackground(Style.PANEL);
		output.setForeground(Style.TEXT);
	}

	void onStateChange(Runnable listener)
	{
		stateListener = listener;
	}

	String text()
	{
		return output.getText();
	}

	boolean isRunning()
	{
		return process != null;
	}

	void start(File project, String task)
	{
		start(project, task, java.util.Collections.emptyList(), java.util.Collections.emptyMap());
	}

	/** The task of the process which is running, or null */
	String runningTask()
	{
		return process == null ? null : task;
	}

	/** Adds a line from the IDE itself */
	void log(String line)
	{
		append(line + "\n");
	}

	void start(File project, String task, List<String> arguments, java.util.Map<String, String> environment)
	{
		boolean windows = System.getProperty("os.name").startsWith("Windows");
		File wrapper = new File(project, windows ? "gradlew.bat" : "gradlew");
		if (!wrapper.isFile())
		{
			output.setText("No Gradle wrapper (" + wrapper.getName() + ") in " + project + "\n");
			return;
		}

		List<String> command = new ArrayList<>();
		if (windows)
		{
			command.add("cmd.exe");
			command.add("/c");
			// cmd doesn't always search the working directory
			command.add(".\\gradlew.bat");
		}
		else
		{
			command.add("sh");
			command.add("gradlew");
		}
		// No daemon, so the game is a child of this process and Stop can end it
		command.add("--no-daemon");
		command.add("--console=plain");
		command.addAll(arguments);
		command.add(task);

		output.setText("> gradlew " + task + "\n");
		Process started;
		try
		{
			ProcessBuilder builder = new ProcessBuilder(command).directory(project).redirectErrorStream(true);
			builder.environment().putAll(environment);
			started = builder.start();
		}
		catch (IOException e)
		{
			append("Couldn't start Gradle: " + e.getMessage() + "\n");
			return;
		}
		process = started;
		this.task = task;
		stateListener.run();

		Thread reader = new Thread(() ->
		{
			try (BufferedReader in = new BufferedReader(
				new InputStreamReader(started.getInputStream(), Charset.defaultCharset())))
			{
				String line;
				while ((line = in.readLine()) != null)
				{
					String text = line + "\n";
					SwingUtilities.invokeLater(() -> append(text));
				}
				int code = started.waitFor();
				SwingUtilities.invokeLater(() -> append("\nFinished with exit code " + code + "\n"));
			}
			catch (IOException e)
			{
				SwingUtilities.invokeLater(() -> append("\nOutput closed: " + e.getMessage() + "\n"));
			}
			catch (InterruptedException e)
			{
				Thread.currentThread().interrupt();
			}
			finally
			{
				SwingUtilities.invokeLater(() ->
				{
					process = null;
					stateListener.run();
				});
			}
		}, "gradle-output");
		reader.setDaemon(true);
		reader.start();
	}

	void stop()
	{
		if (process != null)
		{
			process.descendants().forEach(ProcessHandle::destroyForcibly);
			process.destroyForcibly();
		}
	}

	private void append(String text)
	{
		output.append(text);
		int excess = output.getDocument().getLength() - MAX_CHARS;
		if (excess > 0)
		{
			output.replaceRange("", 0, excess);
		}
		output.setCaretPosition(output.getDocument().getLength());
	}
}
