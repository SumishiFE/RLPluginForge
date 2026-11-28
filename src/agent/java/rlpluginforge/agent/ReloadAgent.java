package rlpluginforge.agent;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs inside the developer client which RLPluginForge launches, and swaps in newly compiled plugin classes
 * when the IDE asks. It listens on this computer only, and only obeys requests carrying the token it wrote.
 *
 * <p>Nothing here may touch RuneLite classes: this runs before the client starts. {@link Reloader} does that.
 */
public final class ReloadAgent
{
	public static void premain(String portFile)
	{
		try
		{
			ServerSocket server = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
			byte[] random = new byte[24];
			new SecureRandom().nextBytes(random);
			StringBuilder token = new StringBuilder();
			for (byte b : random)
			{
				token.append(String.format("%02x", b));
			}
			Files.write(Paths.get(portFile),
				(server.getLocalPort() + "\n" + token + "\n").getBytes(StandardCharsets.UTF_8));

			Thread thread = new Thread(() -> serve(server, token.toString()), "rlpf-reload");
			thread.setDaemon(true);
			thread.start();
		}
		catch (IOException e)
		{
			// The client should still start, just without reloading
			System.err.println("RLPluginForge reload is unavailable: " + e);
		}
	}

	private static void serve(ServerSocket server, String token)
	{
		while (true)
		{
			try (Socket socket = server.accept())
			{
				socket.setSoTimeout(10_000);
				BufferedReader in = new BufferedReader(
					new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
				PrintWriter out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
				if (!token.equals(in.readLine()))
				{
					continue;
				}
				// Folders of compiled classes and resources, ended by an empty line
				List<Path> folders = new ArrayList<>();
				String line;
				while ((line = in.readLine()) != null && !line.isEmpty())
				{
					folders.add(Paths.get(line));
				}
				try
				{
					out.println("OK " + Reloader.reload(folders));
				}
				catch (Throwable e)
				{
					e.printStackTrace();
					Throwable cause = e;
					while (cause.getCause() != null)
					{
						cause = cause.getCause();
					}
					out.println("ERROR " + cause.toString().replace('\n', ' '));
				}
			}
			catch (IOException e)
			{
				System.err.println("RLPluginForge reload: " + e);
			}
		}
	}
}
