package rlpluginforge;

import com.google.gson.GsonBuilder;
import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.function.Supplier;
import java.util.prefs.Preferences;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import static rlpluginforge.JavaLanguageService.map;

/** Lets the user connect a coding agent to the IDE. Off until they turn it on. */
final class AgentPanel extends JPanel
{
	static final String DEFAULT_COMMAND = "claude --mcp-config \"{mcpConfig}\"";
	private static final int PORT = 47811;

	private final Preferences prefs = Preferences.userNodeForPackage(AgentPanel.class);
	private final Supplier<File> project;
	private final McpServer server;
	private final String token;
	private final Path config = JavaLanguageService.HOME.resolve("mcp.json");
	private final JCheckBox enabled = new JCheckBox("Allow agents to connect");
	private final JLabel status = new JLabel();
	private final JTextField command = new JTextField(18);
	private final JButton launch = new JButton("Launch agent in terminal");
	private final JButton copyCommand = new JButton("Copy Claude Code setup command");
	private final JButton copyJson = new JButton("Copy MCP config (JSON)");

	AgentPanel(Supplier<File> project, List<McpServer.Tool> tools)
	{
		super(new BorderLayout());
		this.project = project;

		String saved = prefs.get("agentToken", null);
		if (saved == null)
		{
			byte[] bytes = new byte[24];
			new SecureRandom().nextBytes(bytes);
			saved = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
			prefs.put("agentToken", saved);
		}
		token = saved;
		server = new McpServer(token, tools);

		JPanel form = new JPanel(new GridBagLayout());
		form.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
		GridBagConstraints c = new GridBagConstraints();
		c.gridx = 0;
		c.fill = GridBagConstraints.HORIZONTAL;
		c.weightx = 1;
		c.insets = new Insets(0, 0, 8, 0);

		JComponent[] rows = {
			text("Connect a coding agent so it can see your open files and errors, search RuneLite IDs "
				+ "and run Gradle tasks."),
			enabled,
			status,
			new JLabel("Agent command"),
			command,
			text("{mcpConfig}, {url} and {token} are filled in. The command runs in your project folder "
				+ "and must be installed on your PATH."),
			launch,
			text("Or connect an agent you already have open:"),
			copyCommand,
			copyJson,
			text("The server only accepts connections from this computer. Anything copied here contains "
				+ "your access token, so don't commit or share it.")
		};
		for (JComponent row : rows)
		{
			form.add(row, c);
		}
		c.weighty = 1;
		form.add(new JPanel(), c);
		add(form);

		command.setText(prefs.get("agentCommand", DEFAULT_COMMAND));
		enabled.addActionListener(e -> setEnabledByUser(enabled.isSelected()));
		launch.addActionListener(e -> launch());
		copyCommand.addActionListener(e -> copy("claude mcp add --transport http rlpluginforge " + server.url()
			+ " --header \"Authorization: Bearer " + token + "\""));
		copyJson.addActionListener(e -> copy(configJson()));

		if (prefs.getBoolean("agentsEnabled", false))
		{
			enabled.setSelected(true);
			startServer();
		}
		refresh();
	}

	private static JLabel text(String message)
	{
		JLabel label = new JLabel("<html><div style='width:240px'>" + message + "</div></html>");
		label.setForeground(Style.MUTED);
		return label;
	}

	private void setEnabledByUser(boolean on)
	{
		prefs.putBoolean("agentsEnabled", on);
		if (on)
		{
			startServer();
		}
		else
		{
			server.stop();
			try
			{
				Files.deleteIfExists(config);
			}
			catch (IOException e)
			{
				status.setText("Couldn't remove " + config);
			}
		}
		refresh();
	}

	private void startServer()
	{
		try
		{
			server.start(PORT);
			Files.createDirectories(config.getParent());
			Files.writeString(config, configJson());
		}
		catch (IOException e)
		{
			server.stop();
			enabled.setSelected(false);
			status.setText("Couldn't start: " + e.getMessage());
		}
	}

	private String configJson()
	{
		return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(
			map("mcpServers", map("rlpluginforge", map(
				"type", "http",
				"url", server.url(),
				"headers", map("Authorization", "Bearer " + token)))));
	}

	private void refresh()
	{
		boolean on = server.isRunning();
		status.setText(on ? "Listening on " + server.url() : "Off");
		status.setForeground(on ? Style.GREEN : Style.MUTED);
		launch.setEnabled(on);
		copyCommand.setEnabled(on);
		copyJson.setEnabled(on);
	}

	private void copy(String value)
	{
		Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(value), null);
		status.setText("Copied to clipboard");
	}

	private void launch()
	{
		File dir = project.get();
		if (dir == null)
		{
			status.setText("Open a project first");
			return;
		}
		if (!System.getProperty("os.name").startsWith("Windows"))
		{
			status.setText("Launching is Windows only for now; copy the config instead");
			return;
		}
		prefs.put("agentCommand", command.getText());
		String line = command.getText()
			.replace("{mcpConfig}", config.toString())
			.replace("{url}", server.url())
			.replace("{token}", token);
		try
		{
			// A script avoids quoting the command through several layers
			Path script = JavaLanguageService.HOME.resolve("launch-agent.cmd");
			Files.writeString(script, String.join("\r\n",
				"@echo off",
				"cd /d \"" + dir.getAbsolutePath().replace("%", "%%") + "\"",
				"set \"RLPF_MCP_URL=" + server.url() + "\"",
				"set \"RLPF_MCP_TOKEN=" + token + "\"",
				line,
				""), Charset.defaultCharset());
			new ProcessBuilder("cmd.exe", "/c", "start", "Agent", "cmd.exe", "/k", script.toString()).start();
			status.setText("Launched in a new terminal");
		}
		catch (IOException e)
		{
			status.setText("Couldn't launch: " + e.getMessage());
		}
	}

	void shutdown()
	{
		prefs.put("agentCommand", command.getText());
		server.stop();
	}
}
