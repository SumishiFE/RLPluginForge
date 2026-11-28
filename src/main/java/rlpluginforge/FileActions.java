package rlpluginforge;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/** The project tree's actions: asks what's needed, does it, and keeps the editors in step. */
final class FileActions
{
	private final Component owner;
	private final Supplier<File> project;
	private final EditorTabs editors;
	private final JavaLanguageService language;
	/** Called with the file to select after the files on disk have changed */
	private final Consumer<File> changed;
	/** The file last cut, which a paste moves rather than copies */
	private File cut;

	FileActions(Component owner, Supplier<File> project, EditorTabs editors, JavaLanguageService language,
		Consumer<File> changed)
	{
		this.owner = owner;
		this.project = project;
		this.editors = editors;
		this.language = language;
		this.changed = changed;
	}

	void newJava(File folder, String kind)
	{
		String name = ask("Name of the new " + kind, "New " + kind, "");
		if (name == null)
		{
			return;
		}
		attempt(() ->
		{
			File file = ProjectFiles.createJava(folder, name.replaceFirst("\\.java$", ""), kind);
			changed.accept(file);
			editors.open(file);
		});
	}

	void newFile(File folder)
	{
		String name = ask("Name of the new file", "New file", "");
		if (name == null)
		{
			return;
		}
		attempt(() ->
		{
			String problem = ProjectFiles.problemWith(name);
			if (problem != null)
			{
				throw new IOException(problem);
			}
			File file = new File(folder, name);
			ProjectFiles.create(file, "");
			changed.accept(file);
			editors.open(file);
		});
	}

	void newFolder(File parent, boolean asPackage)
	{
		String what = asPackage ? "package" : "folder";
		String name = ask("Name of the new " + what, "New " + what, "");
		if (name != null)
		{
			attempt(() -> changed.accept(ProjectFiles.createFolder(parent, name, asPackage)));
		}
	}

	void rename(File file)
	{
		if (isProjectRoot(file))
		{
			return;
		}
		boolean java = file.isFile() && file.getName().endsWith(".java");
		String old = java ? file.getName().substring(0, file.getName().length() - 5) : file.getName();
		String name = ask(java ? "New class name" : "New name", "Rename " + file.getName(), old);
		if (name == null)
		{
			return;
		}
		if (java)
		{
			name = name.replaceFirst("\\.java$", "");
		}
		if (name.equals(old))
		{
			return;
		}
		if (java && ProjectFiles.isClassName(name) && renameClass(file, old, name))
		{
			return;
		}
		move(file, java ? name + ".java" : name);
	}

	/**
	 * Has the language server rename the class and everything using it, then renames the file.
	 *
	 * @return false if the server can't help, leaving only the file to rename
	 */
	private boolean renameClass(File file, String old, String name)
	{
		if (new File(file.getParentFile(), name + ".java").exists() && !name.equalsIgnoreCase(old))
		{
			return false;
		}
		// The server must see what is in the editors
		if (!editors.saveAll())
		{
			return true;
		}
		String source;
		try
		{
			source = Files.readString(file.toPath(), StandardCharsets.UTF_8);
		}
		catch (IOException e)
		{
			return false;
		}
		Matcher declaration = Pattern.compile("\\b(?:class|interface|enum|record)\\s+(" + Pattern.quote(old) + ")\\b")
			.matcher(source);
		if (!language.isReady() || !declaration.find())
		{
			return !confirm("Java isn't ready to update the code that uses this class. Rename only the file?",
				"Rename file");
		}
		String before = source.substring(0, declaration.start(1));
		int line = (int) before.chars().filter(c -> c == '\n').count();
		int column = before.length() - before.lastIndexOf('\n') - 1;
		language.rename(file, line, column, name).orTimeout(30, TimeUnit.SECONDS).whenComplete((result, error) ->
			SwingUtilities.invokeLater(() ->
			{
				if (error != null || !result.isJsonObject() || !result.getAsJsonObject().has("changes"))
				{
					if (confirm("Java couldn't update the code that uses this class. Rename only the file?",
						"Rename file"))
					{
						move(file, name + ".java");
					}
					return;
				}
				// Edits made while waiting would be in the way
				if (!editors.saveAll())
				{
					return;
				}
				attempt(() ->
				{
					applyChanges(result.getAsJsonObject().getAsJsonObject("changes"));
					editors.reloadChanged();
				});
				move(file, name + ".java");
			}));
		return true;
	}

	/** Writes a server's changes to files in the project */
	private void applyChanges(JsonObject changes) throws IOException
	{
		Path root = project.get().toPath().toAbsolutePath().normalize();
		// Work everything out before writing anything
		Map<Path, String> results = new LinkedHashMap<>();
		for (Map.Entry<String, JsonElement> change : changes.entrySet())
		{
			Path path = JavaLanguageService.toPath(change.getKey());
			if (path != null && path.startsWith(root))
			{
				results.put(path, ProjectFiles.applyEdits(Files.readString(path, StandardCharsets.UTF_8),
					change.getValue().getAsJsonArray()));
			}
		}
		for (Map.Entry<Path, String> result : results.entrySet())
		{
			Files.writeString(result.getKey(), result.getValue(), StandardCharsets.UTF_8);
		}
	}

	private void move(File file, String name)
	{
		if (!editors.saveUnder(file))
		{
			return;
		}
		List<File> open = editors.closeUnder(file);
		try
		{
			File renamed = ProjectFiles.rename(file, name);
			open.forEach(f -> editors.open(moved(f, file, renamed)));
			changed.accept(renamed);
		}
		catch (IOException e)
		{
			open.forEach(editors::open);
			error(e);
		}
	}

	/** Where a file ended up after one of its folders, or itself, was moved */
	private static File moved(File file, File from, File to)
	{
		Path relative = JavaLanguageService.key(from).relativize(JavaLanguageService.key(file));
		return relative.toString().isEmpty() ? to : new File(to, relative.toString());
	}

	void delete(File file)
	{
		if (isProjectRoot(file))
		{
			return;
		}
		boolean bin = Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.MOVE_TO_TRASH);
		String what = file.isDirectory() ? "the folder " + file.getName() + " and everything in it" : file.getName();
		String unsaved = editors.hasUnsavedUnder(file) ? "\nUnsaved changes will be lost." : "";
		if (!confirm((bin ? "Move " + what + " to the Recycle Bin?" : "Permanently delete " + what + "?") + unsaved,
			"Delete"))
		{
			return;
		}
		attempt(() ->
		{
			if (bin)
			{
				if (!Desktop.getDesktop().moveToTrash(file))
				{
					throw new IOException("Couldn't move " + file.getName() + " to the Recycle Bin.");
				}
			}
			else
			{
				ProjectFiles.deletePermanently(file);
			}
			editors.closeUnder(file);
			changed.accept(file.getParentFile());
		});
	}

	void copy(File file, boolean thenMove)
	{
		cut = thenMove && !isProjectRoot(file) ? file : null;
		// As files, so they can also be pasted into the system's file manager
		clipboard().setContents(new Transferable()
		{
			@Override
			public DataFlavor[] getTransferDataFlavors()
			{
				return new DataFlavor[]{DataFlavor.javaFileListFlavor};
			}

			@Override
			public boolean isDataFlavorSupported(DataFlavor flavor)
			{
				return DataFlavor.javaFileListFlavor.equals(flavor);
			}

			@Override
			public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException
			{
				if (!isDataFlavorSupported(flavor))
				{
					throw new UnsupportedFlavorException(flavor);
				}
				return Collections.singletonList(file);
			}
		}, null);
	}

	@SuppressWarnings("unchecked")
	void paste(File folder)
	{
		List<File> files;
		try
		{
			if (!clipboard().isDataFlavorAvailable(DataFlavor.javaFileListFlavor))
			{
				return;
			}
			files = (List<File>) clipboard().getData(DataFlavor.javaFileListFlavor);
		}
		catch (IOException | UnsupportedFlavorException | IllegalStateException e)
		{
			error(e);
			return;
		}
		for (File source : files)
		{
			boolean move = cut != null && cut.equals(source);
			if (move && !editors.saveUnder(source))
			{
				return;
			}
			List<File> open = move ? editors.closeUnder(source) : Collections.emptyList();
			try
			{
				File result = ProjectFiles.paste(source, folder, move);
				open.forEach(f -> editors.open(moved(f, source, result)));
				if (move)
				{
					cut = null;
				}
				changed.accept(result);
			}
			catch (IOException e)
			{
				open.forEach(editors::open);
				error(e);
			}
		}
	}

	void copyPath(File file)
	{
		clipboard().setContents(new StringSelection(file.getAbsolutePath()), null);
	}

	void showInExplorer(File file)
	{
		attempt(() ->
		{
			if (System.getProperty("os.name").startsWith("Windows") && file.isFile())
			{
				// Opens the folder with the file selected
				new ProcessBuilder("explorer.exe", "/select,", file.getAbsolutePath()).start();
			}
			else
			{
				Desktop.getDesktop().open(file.isDirectory() ? file : file.getParentFile());
			}
		});
	}

	boolean isProjectRoot(File file)
	{
		return project.get() == null || file.equals(project.get());
	}

	private static Clipboard clipboard()
	{
		return Toolkit.getDefaultToolkit().getSystemClipboard();
	}

	private String ask(String question, String title, String suggestion)
	{
		Object answer = JOptionPane.showInputDialog(owner, question, title, JOptionPane.PLAIN_MESSAGE, null, null,
			suggestion);
		return answer == null || answer.toString().trim().isEmpty() ? null : answer.toString().trim();
	}

	private boolean confirm(String question, String title)
	{
		return JOptionPane.showConfirmDialog(owner, question, title, JOptionPane.OK_CANCEL_OPTION)
			== JOptionPane.OK_OPTION;
	}

	private interface Action
	{
		void run() throws IOException;
	}

	private void attempt(Action action)
	{
		try
		{
			action.run();
		}
		catch (IOException | UnsupportedOperationException | SecurityException e)
		{
			error(e);
		}
	}

	private void error(Exception e)
	{
		JOptionPane.showMessageDialog(owner, e.getMessage(), "Couldn't do that", JOptionPane.ERROR_MESSAGE);
	}
}
