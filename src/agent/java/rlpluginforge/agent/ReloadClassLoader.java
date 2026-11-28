package rlpluginforge.agent;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.net.URLClassLoader;
import net.runelite.client.util.ReflectUtil;

/**
 * Loads the plugin's own classes and resources from a copy of the build output, ahead of the ones the client
 * started with. Everything else comes from the client. It offers RuneLite the same private lookup its Plugin
 * Hub loader does, which event subscriptions need.
 */
final class ReloadClassLoader extends URLClassLoader implements ReflectUtil.PrivateLookupableClassLoader
{
	private MethodHandles.Lookup lookup;

	ReloadClassLoader(URL[] urls, ClassLoader parent)
	{
		super(urls, parent);
		ReflectUtil.installLookupHelper(this);
	}

	@Override
	protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException
	{
		synchronized (getClassLoadingLock(name))
		{
			Class<?> loaded = findLoadedClass(name);
			if (loaded == null && findResource(name.replace('.', '/') + ".class") != null)
			{
				loaded = findClass(name);
			}
			if (loaded == null)
			{
				return super.loadClass(name, resolve);
			}
			if (resolve)
			{
				resolveClass(loaded);
			}
			return loaded;
		}
	}

	@Override
	public URL getResource(String name)
	{
		URL own = findResource(name);
		return own != null ? own : super.getResource(name);
	}

	@Override
	public Class<?> defineClass0(String name, byte[] bytes, int offset, int length) throws ClassFormatError
	{
		return defineClass(name, bytes, offset, length);
	}

	@Override
	public MethodHandles.Lookup getLookup()
	{
		return lookup;
	}

	@Override
	public void setLookup(MethodHandles.Lookup lookup)
	{
		this.lookup = lookup;
	}
}
