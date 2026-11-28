package rlpluginforge;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.WString;
import com.sun.jna.ptr.PointerByReference;
import java.awt.FileDialog;
import java.awt.Frame;
import java.awt.SecondaryLoop;
import java.awt.Toolkit;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.swing.JFileChooser;

/**
 * Asks for a folder with the system's own window: File Explorer's on Windows, Finder's on macOS, and KDE's or
 * GNOME's on Linux. Java's built in chooser is only used if none of those can be opened.
 */
final class FolderPicker
{
	/** @return the chosen folder, or null if the user cancelled. Call from the Swing thread. */
	static File choose(Frame owner, File start)
	{
		String os = System.getProperty("os.name");
		try
		{
			if (os.startsWith("Windows"))
			{
				Pointer window = owner == null || !owner.isDisplayable() ? null : Native.getWindowPointer(owner);
				return waitFor(() -> windows(window, start));
			}
			if (os.startsWith("Mac"))
			{
				return mac(owner, start);
			}
			List<String> command = linuxCommand(start, System.getenv("XDG_CURRENT_DESKTOP"),
				FolderPicker::installed);
			if (command != null)
			{
				return waitFor(() -> run(command));
			}
		}
		catch (RuntimeException | UnsatisfiedLinkError e)
		{
			System.err.println("System folder window unavailable: " + e);
		}
		JFileChooser chooser = new JFileChooser(start);
		chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
		return chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION ? chooser.getSelectedFile() : null;
	}

	/** Runs a blocking dialog on its own thread while the IDE keeps painting */
	private static File waitFor(Supplier<File> dialog)
	{
		SecondaryLoop loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
		AtomicReference<File> result = new AtomicReference<>();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		Thread thread = new Thread(() ->
		{
			try
			{
				result.set(dialog.get());
			}
			catch (Throwable e)
			{
				failure.set(e);
			}
			finally
			{
				// Queued, so that it can't run before the loop has been entered
				java.awt.EventQueue.invokeLater(loop::exit);
			}
		}, "folder-picker");
		thread.start();
		loop.enter();
		if (failure.get() != null)
		{
			throw new IllegalStateException(failure.get());
		}
		return result.get();
	}

	// ---- Windows: the IFileOpenDialog COM interface, the same window File Explorer programs use ----

	private static final int PICK_FOLDERS = 0x20;
	private static final int FILE_SYSTEM_ONLY = 0x40;
	private static final int CANCELLED = 0x800704C7;
	private static final int FILE_SYSTEM_PATH = 0x80058000;

	// Positions of the methods in the interfaces' tables
	private static final int RELEASE = 2;
	private static final int SHOW = 3;
	private static final int SET_OPTIONS = 9;
	private static final int GET_OPTIONS = 10;
	private static final int SET_FOLDER = 12;
	private static final int SET_TITLE = 17;
	private static final int GET_RESULT = 20;
	private static final int GET_DISPLAY_NAME = 5;

	private static File windows(Pointer owner, File start)
	{
		NativeLibrary ole = NativeLibrary.getInstance("ole32");
		// Dialogs need a single threaded apartment
		check(ole.getFunction("CoInitializeEx").invokeInt(new Object[]{null, 2}));
		try
		{
			PointerByReference created = new PointerByReference();
			check(ole.getFunction("CoCreateInstance").invokeInt(new Object[]{
				guid("DC1C5A9C-E88A-4dde-A5A1-60F82A20AEF7"), null, 1,
				guid("d57c7288-d4ad-4768-be02-9d969532d960"), created}));
			Pointer dialog = created.getValue();
			try
			{
				PointerByReference options = new PointerByReference();
				check(call(dialog, GET_OPTIONS, options));
				int current = (int) Pointer.nativeValue(options.getValue());
				check(call(dialog, SET_OPTIONS, current | PICK_FOLDERS | FILE_SYSTEM_ONLY));
				call(dialog, SET_TITLE, new WString("Open plugin project"));
				if (start != null)
				{
					startAt(dialog, start);
				}
				int shown = call(dialog, SHOW, owner);
				if (shown == CANCELLED)
				{
					return null;
				}
				check(shown);
				PointerByReference item = new PointerByReference();
				check(call(dialog, GET_RESULT, item));
				try
				{
					PointerByReference name = new PointerByReference();
					check(call(item.getValue(), GET_DISPLAY_NAME, FILE_SYSTEM_PATH, name));
					String path = name.getValue().getWideString(0);
					ole.getFunction("CoTaskMemFree").invokeVoid(new Object[]{name.getValue()});
					return new File(path);
				}
				finally
				{
					call(item.getValue(), RELEASE);
				}
			}
			finally
			{
				call(dialog, RELEASE);
			}
		}
		finally
		{
			ole.getFunction("CoUninitialize").invokeVoid(new Object[0]);
		}
	}

	/** Opens the dialog in a folder. Not being able to is no reason to fail. */
	private static void startAt(Pointer dialog, File start)
	{
		PointerByReference folder = new PointerByReference();
		int result = NativeLibrary.getInstance("shell32").getFunction("SHCreateItemFromParsingName").invokeInt(
			new Object[]{new WString(start.getAbsolutePath()), null,
				guid("43826d1e-e718-42ee-bc55-a1e261c37bfe"), folder});
		if (result >= 0)
		{
			call(dialog, SET_FOLDER, folder.getValue());
			call(folder.getValue(), RELEASE);
		}
	}

	private static int call(Pointer object, int method, Object... arguments)
	{
		Pointer table = object.getPointer(0);
		Function function = Function.getFunction(table.getPointer((long) method * Native.POINTER_SIZE),
			Function.ALT_CONVENTION);
		Object[] all = new Object[arguments.length + 1];
		all[0] = object;
		System.arraycopy(arguments, 0, all, 1, arguments.length);
		return function.invokeInt(all);
	}

	private static void check(int result)
	{
		if (result < 0)
		{
			throw new IllegalStateException(String.format("Windows error 0x%08X", result));
		}
	}

	/** A GUID as Windows lays it out in memory: the first three parts little endian */
	static Memory guid(String text)
	{
		UUID id = UUID.fromString(text);
		Memory memory = new Memory(16);
		memory.setInt(0, (int) (id.getMostSignificantBits() >>> 32));
		memory.setShort(4, (short) (id.getMostSignificantBits() >>> 16));
		memory.setShort(6, (short) id.getMostSignificantBits());
		for (int i = 0; i < 8; i++)
		{
			memory.setByte(8 + i, (byte) (id.getLeastSignificantBits() >>> (56 - 8 * i)));
		}
		return memory;
	}

	// ---- macOS and Linux ----

	private static File mac(Frame owner, File start)
	{
		System.setProperty("apple.awt.fileDialogForDirectories", "true");
		try
		{
			FileDialog dialog = new FileDialog(owner, "Open plugin project");
			if (start != null)
			{
				dialog.setDirectory(start.getAbsolutePath());
			}
			dialog.setVisible(true);
			return dialog.getFile() == null ? null : new File(dialog.getDirectory(), dialog.getFile());
		}
		finally
		{
			System.setProperty("apple.awt.fileDialogForDirectories", "false");
		}
	}

	/** The desktop's own dialog program, preferring the one matching the desktop, or null if neither exists */
	static List<String> linuxCommand(File start, String desktop, java.util.function.Predicate<String> installed)
	{
		String from = start != null ? start.getAbsolutePath() : System.getProperty("user.home");
		List<String> kde = Arrays.asList("kdialog", "--title", "Open plugin project", "--getexistingdirectory", from);
		List<String> gnome = Arrays.asList("zenity", "--file-selection", "--directory",
			"--title=Open plugin project", "--filename=" + from + "/");
		List<List<String>> order = desktop != null && desktop.toUpperCase().contains("KDE")
			? Arrays.asList(kde, gnome) : Arrays.asList(gnome, kde);
		return order.stream().filter(c -> installed.test(c.get(0))).findFirst().orElse(null);
	}

	private static boolean installed(String program)
	{
		String path = System.getenv("PATH");
		return path != null && Arrays.stream(path.split(File.pathSeparator))
			.anyMatch(dir -> new File(dir, program).canExecute());
	}

	private static File run(List<String> command)
	{
		try
		{
			Process process = new ProcessBuilder(new ArrayList<>(command))
				.redirectError(ProcessBuilder.Redirect.DISCARD).start();
			String chosen;
			try (BufferedReader out = new BufferedReader(
				new InputStreamReader(process.getInputStream(), Charset.defaultCharset())))
			{
				chosen = out.readLine();
			}
			// Both programs exit with 1 when cancelled
			return process.waitFor() == 0 && chosen != null && !chosen.isEmpty() ? new File(chosen) : null;
		}
		catch (IOException e)
		{
			throw new IllegalStateException(e);
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
			return null;
		}
	}
}
