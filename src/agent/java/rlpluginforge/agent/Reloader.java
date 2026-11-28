package rlpluginforge.agent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.swing.SwingUtilities;
import net.runelite.client.RuneLite;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.ExternalPluginsChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;

/** Replaces running plugins with freshly compiled versions. */
final class Reloader
{
	private interface Task
	{
		void run() throws Exception;
	}

	/** @return a line saying what happened */
	static String reload(List<Path> folders) throws Exception
	{
		if (RuneLite.getInjector() == null)
		{
			throw new IllegalStateException("RuneLite is still starting");
		}
		PluginManager manager = RuneLite.getInjector().getInstance(PluginManager.class);
		EventBus eventBus = RuneLite.getInjector().getInstance(EventBus.class);

		// A copy, so compiling again doesn't change files under the running plugin
		List<URL> urls = new ArrayList<>();
		List<String> classNames = new ArrayList<>();
		Path copy = Files.createTempDirectory("rlpf-reload");
		for (int i = 0; i < folders.size(); i++)
		{
			Path from = folders.get(i);
			if (!Files.isDirectory(from))
			{
				continue;
			}
			Path to = copy.resolve(Integer.toString(i));
			copyTree(from, to);
			urls.add(to.toUri().toURL());
			try (Stream<Path> files = Files.walk(to))
			{
				files.filter(f -> f.toString().endsWith(".class"))
					.map(f -> to.relativize(f).toString())
					.map(f -> f.substring(0, f.length() - 6).replace('\\', '.').replace('/', '.'))
					.forEach(classNames::add);
			}
		}

		// Load everything before stopping anything, so a broken build leaves the old plugin running
		ClassLoader loader = new ReloadClassLoader(urls.toArray(new URL[0]), Reloader.class.getClassLoader());
		List<Class<?>> plugins = new ArrayList<>();
		for (String name : classNames)
		{
			Class<?> type = loader.loadClass(name);
			if (Plugin.class.isAssignableFrom(type) && type.isAnnotationPresent(PluginDescriptor.class)
				&& !Modifier.isAbstract(type.getModifiers()))
			{
				plugins.add(type);
			}
		}
		if (plugins.isEmpty())
		{
			throw new IllegalStateException("No plugin class found in the build output");
		}

		List<String> names = plugins.stream().map(Class::getName).collect(Collectors.toList());
		List<Plugin> old = manager.getPlugins().stream()
			.filter(p -> names.contains(p.getClass().getName()))
			.collect(Collectors.toList());
		onSwingThread(() ->
		{
			for (Plugin plugin : old)
			{
				manager.stopPlugin(plugin);
				manager.remove(plugin);
			}
		});

		List<Plugin> loaded = new ArrayList<>();
		List<String> disabled = new ArrayList<>();
		try
		{
			loaded.addAll(manager.loadPlugins(plugins, null));
			// RuneLite only logs a plugin it can't construct, and leaves it out
			if (loaded.size() != plugins.size())
			{
				throw new IllegalStateException("The new plugin couldn't be created, see the client log above");
			}
			manager.loadDefaultPluginConfiguration(loaded);
			onSwingThread(() ->
			{
				for (Plugin plugin : loaded)
				{
					if (!manager.startPlugin(plugin))
					{
						disabled.add(plugin.getName());
					}
				}
			});
		}
		catch (Throwable e)
		{
			// Take the broken version out and put the previous one back
			onSwingThread(() ->
			{
				for (Plugin plugin : loaded)
				{
					manager.stopPlugin(plugin);
					manager.remove(plugin);
				}
				for (Plugin plugin : old)
				{
					manager.add(plugin);
					manager.startPlugin(plugin);
				}
			});
			eventBus.post(new ExternalPluginsChanged());
			throw e;
		}
		// Refreshes the plugin list in the sidebar
		eventBus.post(new ExternalPluginsChanged());

		String result = "Reloaded " + loaded.stream().map(Plugin::getName).collect(Collectors.joining(", "));
		return disabled.isEmpty() ? result : result + " (turned off in the client: " + String.join(", ", disabled) + ")";
	}

	private static void onSwingThread(Task task) throws InterruptedException, InvocationTargetException
	{
		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				task.run();
			}
			catch (Exception e)
			{
				throw new RuntimeException(e);
			}
		});
	}

	private static void copyTree(Path from, Path to) throws IOException
	{
		try (Stream<Path> files = Files.walk(from))
		{
			files.forEach(source ->
			{
				try
				{
					Files.copy(source, to.resolve(from.relativize(source).toString()));
				}
				catch (IOException e)
				{
					throw new UncheckedIOException(e);
				}
			});
		}
	}
}
