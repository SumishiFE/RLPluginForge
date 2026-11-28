package rlpluginforge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import static rlpluginforge.JavaLanguageService.map;

/**
 * A small Model Context Protocol server, so coding agents can work with the IDE. It only listens on
 * this computer and every request needs the token.
 */
final class McpServer
{
	static final class Tool
	{
		final String name;
		final String description;
		final Map<String, Object> inputSchema;
		private final transient Function<JsonObject, String> handler;

		Tool(String name, String description, Map<String, Object> inputSchema, Function<JsonObject, String> handler)
		{
			this.name = name;
			this.description = description;
			this.inputSchema = inputSchema;
			this.handler = handler;
		}
	}

	private static final int MAX_BODY = 1_000_000;

	private final Gson gson = new GsonBuilder().excludeFieldsWithModifiers(java.lang.reflect.Modifier.TRANSIENT,
		java.lang.reflect.Modifier.STATIC).create();
	private final List<Tool> tools = new ArrayList<>();
	private final String token;
	private HttpServer server;
	private ExecutorService executor;

	McpServer(String token, List<Tool> tools)
	{
		this.token = token;
		this.tools.addAll(tools);
	}

	/** Starts on the given port, or any free one if it's taken. */
	void start(int port) throws IOException
	{
		InetAddress loopback = InetAddress.getByName("127.0.0.1");
		try
		{
			server = HttpServer.create(new InetSocketAddress(loopback, port), 0);
		}
		catch (java.net.BindException e)
		{
			server = HttpServer.create(new InetSocketAddress(loopback, 0), 0);
		}
		server.createContext("/mcp", this::handle);
		executor = Executors.newFixedThreadPool(2, r ->
		{
			Thread t = new Thread(r, "mcp-server");
			t.setDaemon(true);
			return t;
		});
		server.setExecutor(executor);
		server.start();
	}

	void stop()
	{
		if (server != null)
		{
			server.stop(0);
			executor.shutdownNow();
			server = null;
		}
	}

	boolean isRunning()
	{
		return server != null;
	}

	String url()
	{
		return "http://127.0.0.1:" + server.getAddress().getPort() + "/mcp";
	}

	private void handle(HttpExchange exchange) throws IOException
	{
		try
		{
			// Browsers send an Origin header, agents don't. Refusing it stops web pages reaching the IDE.
			if (exchange.getRequestHeaders().containsKey("Origin"))
			{
				reply(exchange, 403, null);
				return;
			}
			String auth = exchange.getRequestHeaders().getFirst("Authorization");
			if (auth == null || !MessageDigest.isEqual(auth.getBytes(StandardCharsets.UTF_8),
				("Bearer " + token).getBytes(StandardCharsets.UTF_8)))
			{
				reply(exchange, 401, null);
				return;
			}
			if (!exchange.getRequestMethod().equals("POST"))
			{
				reply(exchange, 405, null);
				return;
			}
			byte[] body = exchange.getRequestBody().readNBytes(MAX_BODY);
			JsonObject message;
			try
			{
				message = new JsonParser().parse(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
			}
			catch (RuntimeException e)
			{
				reply(exchange, 400, null);
				return;
			}
			if (!message.has("id") || !message.has("method"))
			{
				reply(exchange, 202, null);
				return;
			}
			reply(exchange, 200, respond(message));
		}
		finally
		{
			exchange.close();
		}
	}

	private JsonObject respond(JsonObject message)
	{
		JsonObject response = new JsonObject();
		response.addProperty("jsonrpc", "2.0");
		response.add("id", message.get("id"));
		JsonObject params = message.has("params") ? message.getAsJsonObject("params") : new JsonObject();
		String method = message.get("method").getAsString();
		switch (method)
		{
			case "initialize":
				String version = params.has("protocolVersion")
					? params.get("protocolVersion").getAsString() : "2025-03-26";
				response.add("result", gson.toJsonTree(map(
					"protocolVersion", version,
					"capabilities", map("tools", map()),
					"serverInfo", map("name", "rlpluginforge", "version", "0.2"))));
				break;
			case "ping":
				response.add("result", new JsonObject());
				break;
			case "tools/list":
				response.add("result", gson.toJsonTree(map("tools", tools)));
				break;
			case "tools/call":
				response.add("result", call(params));
				break;
			default:
				response.add("error", gson.toJsonTree(map("code", -32601, "message", "Unknown method " + method)));
		}
		return response;
	}

	private JsonElement call(JsonObject params)
	{
		String name = params.has("name") ? params.get("name").getAsString() : "";
		JsonObject arguments = params.has("arguments") ? params.getAsJsonObject("arguments") : new JsonObject();
		String text;
		boolean failed = false;
		try
		{
			Tool tool = tools.stream().filter(t -> t.name.equals(name)).findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Unknown tool " + name));
			text = tool.handler.apply(arguments);
		}
		catch (RuntimeException e)
		{
			text = e.getMessage() == null ? e.toString() : e.getMessage();
			failed = true;
		}
		JsonObject content = new JsonObject();
		content.addProperty("type", "text");
		content.addProperty("text", text);
		JsonArray list = new JsonArray();
		list.add(content);
		JsonObject result = new JsonObject();
		result.add("content", list);
		result.addProperty("isError", failed);
		return result;
	}

	private void reply(HttpExchange exchange, int status, JsonObject body) throws IOException
	{
		if (body == null)
		{
			exchange.sendResponseHeaders(status, -1);
			return;
		}
		byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		exchange.getResponseBody().write(bytes);
	}
}
