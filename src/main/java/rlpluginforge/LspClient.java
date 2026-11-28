package rlpluginforge;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

/** The JSON-RPC transport of the Language Server Protocol, over a process's standard streams. */
final class LspClient
{
	private final Gson gson = new Gson();
	private final Process process;
	private final BiConsumer<String, JsonObject> notifications;
	private final Runnable onExit;
	private final AtomicInteger nextId = new AtomicInteger();
	private final Map<Integer, CompletableFuture<JsonElement>> pending = new ConcurrentHashMap<>();
	// A single thread, so messages stay in order and the UI never blocks on a full pipe
	private final ExecutorService writer = Executors.newSingleThreadExecutor(r ->
	{
		Thread t = new Thread(r, "lsp-writer");
		t.setDaemon(true);
		return t;
	});

	LspClient(Process process, BiConsumer<String, JsonObject> notifications, Runnable onExit)
	{
		this.process = process;
		this.notifications = notifications;
		this.onExit = onExit;
		Thread reader = new Thread(this::read, "lsp-reader");
		reader.setDaemon(true);
		reader.start();
	}

	CompletableFuture<JsonElement> request(String method, Object params)
	{
		int id = nextId.incrementAndGet();
		CompletableFuture<JsonElement> future = new CompletableFuture<>();
		pending.put(id, future);
		JsonObject message = new JsonObject();
		message.addProperty("id", id);
		message.addProperty("method", method);
		message.add("params", gson.toJsonTree(params));
		send(message);
		return future;
	}

	void notify(String method, Object params)
	{
		JsonObject message = new JsonObject();
		message.addProperty("method", method);
		message.add("params", gson.toJsonTree(params));
		send(message);
	}

	void close()
	{
		writer.shutdownNow();
		process.descendants().forEach(ProcessHandle::destroyForcibly);
		process.destroyForcibly();
	}

	private void send(JsonObject message)
	{
		message.addProperty("jsonrpc", "2.0");
		byte[] body = message.toString().getBytes(StandardCharsets.UTF_8);
		if (writer.isShutdown())
		{
			return;
		}
		writer.execute(() ->
		{
			try
			{
				OutputStream out = process.getOutputStream();
				out.write(("Content-Length: " + body.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
				out.write(body);
				out.flush();
			}
			catch (IOException ignored)
			{
				// The reader notices the server has gone
			}
		});
	}

	private void read()
	{
		try (InputStream in = new BufferedInputStream(process.getInputStream()))
		{
			while (true)
			{
				int length = -1;
				String header;
				while (!(header = readLine(in)).isEmpty())
				{
					if (header.startsWith("Content-Length:"))
					{
						length = Integer.parseInt(header.substring(15).trim());
					}
				}
				if (length < 0)
				{
					continue;
				}
				byte[] body = in.readNBytes(length);
				if (body.length < length)
				{
					break;
				}
				try
				{
					handle(new JsonParser().parse(new String(body, StandardCharsets.UTF_8)).getAsJsonObject());
				}
				catch (RuntimeException e)
				{
					e.printStackTrace();
				}
			}
		}
		catch (IOException ignored)
		{
			// Server exited
		}
		pending.values().forEach(f -> f.completeExceptionally(new IOException("Language server stopped")));
		pending.clear();
		onExit.run();
	}

	private void handle(JsonObject message)
	{
		if (!message.has("method"))
		{
			CompletableFuture<JsonElement> future = pending.remove(message.get("id").getAsInt());
			if (future == null)
			{
				return;
			}
			if (message.has("error"))
			{
				future.completeExceptionally(new IOException(message.get("error").toString()));
			}
			else
			{
				future.complete(message.has("result") ? message.get("result") : JsonNull.INSTANCE);
			}
			return;
		}

		String method = message.get("method").getAsString();
		JsonObject params = message.has("params") && message.get("params").isJsonObject()
			? message.getAsJsonObject("params") : new JsonObject();
		if (!message.has("id"))
		{
			notifications.accept(method, params);
			return;
		}

		// A request from the server, which must be answered
		JsonObject reply = new JsonObject();
		reply.add("id", message.get("id"));
		if (method.equals("workspace/configuration"))
		{
			JsonArray result = new JsonArray();
			params.getAsJsonArray("items").forEach(i -> result.add(JsonNull.INSTANCE));
			reply.add("result", result);
		}
		else if (method.equals("workspace/applyEdit"))
		{
			JsonObject result = new JsonObject();
			result.addProperty("applied", false);
			reply.add("result", result);
		}
		else
		{
			reply.add("result", JsonNull.INSTANCE);
		}
		// Gson drops null members by default, so write this one as text
		send(reply);
	}

	private static String readLine(InputStream in) throws IOException
	{
		StringBuilder line = new StringBuilder();
		int c;
		while ((c = in.read()) != '\n')
		{
			if (c < 0)
			{
				throw new EOFException();
			}
			if (c != '\r')
			{
				line.append((char) c);
			}
		}
		return line.toString();
	}
}
