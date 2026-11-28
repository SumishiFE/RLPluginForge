package rlpluginforge;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Desktop;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.Window;
import java.io.IOException;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JColorChooser;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;

/** Pick a theme, change any colour with a live preview, and save the result. */
final class ThemeDialog extends JDialog
{
	private final JComboBox<UiTheme> themes = new JComboBox<>();
	private final Map<String, JButton> swatches = new LinkedHashMap<>();
	private boolean loading;

	ThemeDialog(Window owner)
	{
		super(owner, "Appearance", ModalityType.MODELESS);
		setDefaultCloseOperation(DISPOSE_ON_CLOSE);

		JPanel top = new JPanel(new GridLayout(0, 2, 10, 8));
		top.add(new JLabel("Theme"));
		top.add(themes);
		top.add(new JLabel("Editor font"));
		JComboBox<String> font = new JComboBox<>(Style.codeFonts().toArray(new String[0]));
		font.setSelectedItem(Style.codeFont().getFamily());
		top.add(font);
		top.add(new JLabel("Editor font size"));
		JSpinner size = new JSpinner(new SpinnerNumberModel(Style.codeSize(), 8, 36, 1));
		top.add(size);
		font.addActionListener(e -> Style.setCodeFont((String) font.getSelectedItem(), (Integer) size.getValue()));
		size.addChangeListener(e -> Style.setCodeFont((String) font.getSelectedItem(), (Integer) size.getValue()));

		JPanel colors = new JPanel(new GridLayout(0, 2, 10, 4));
		colors.setBorder(BorderFactory.createEmptyBorder(12, 0, 12, 0));
		UiTheme.KEYS.forEach((key, label) ->
		{
			JButton swatch = new JButton();
			swatch.setHorizontalAlignment(JButton.LEFT);
			swatch.addActionListener(e -> pick(key, label));
			swatches.put(key, swatch);
			JPanel row = new JPanel(new BorderLayout(8, 0));
			row.add(new JLabel(label), BorderLayout.CENTER);
			row.add(swatch, BorderLayout.EAST);
			colors.add(row);
		});

		JButton save = new JButton("Save as my theme...");
		save.addActionListener(e -> saveAs());
		JButton folder = new JButton("Open themes folder");
		folder.addActionListener(e -> openFolder());
		JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
		buttons.add(folder);
		buttons.add(save);

		JPanel content = new JPanel(new BorderLayout());
		content.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
		content.add(top, BorderLayout.NORTH);
		content.add(colors, BorderLayout.CENTER);
		content.add(buttons, BorderLayout.SOUTH);
		setContentPane(content);

		reload();
		themes.addActionListener(e ->
		{
			if (!loading && themes.getSelectedItem() != null)
			{
				Style.apply((UiTheme) themes.getSelectedItem(), true);
				showColors();
			}
		});

		pack();
		setLocationRelativeTo(owner);
	}

	private void reload()
	{
		loading = true;
		themes.removeAllItems();
		UiTheme.all().forEach(t ->
		{
			themes.addItem(t);
			if (t.name.equals(Style.theme().name))
			{
				themes.setSelectedItem(t);
			}
		});
		loading = false;
		showColors();
	}

	private void showColors()
	{
		swatches.forEach((key, button) ->
		{
			Color color = Style.theme().get(key);
			button.setText(UiTheme.hex(color));
			button.setIcon(new Icon()
			{
				@Override
				public void paintIcon(Component c, Graphics g, int x, int y)
				{
					g.setColor(color);
					g.fillRect(x, y, 14, 14);
					g.setColor(Style.MUTED);
					g.drawRect(x, y, 14, 14);
				}

				@Override
				public int getIconWidth()
				{
					return 15;
				}

				@Override
				public int getIconHeight()
				{
					return 15;
				}
			});
		});
	}

	private void pick(String key, String label)
	{
		Color chosen = JColorChooser.showDialog(this, label, Style.theme().get(key));
		if (chosen != null)
		{
			// A preview until saved
			Style.apply(Style.theme().with(key, chosen), false);
			showColors();
		}
	}

	private void saveAs()
	{
		String suggested = Style.theme().isBuiltIn() ? "My " + Style.theme().name : Style.theme().name;
		Object name = JOptionPane.showInputDialog(this, "Theme name", "Save theme",
			JOptionPane.PLAIN_MESSAGE, null, null, suggested);
		if (name == null || name.toString().trim().isEmpty())
		{
			return;
		}
		UiTheme theme = Style.theme().renamed(name.toString().trim());
		if (theme.isBuiltIn())
		{
			JOptionPane.showMessageDialog(this, "That name belongs to a built in theme. Pick another.");
			return;
		}
		try
		{
			theme.save();
			Style.apply(theme, true);
			reload();
		}
		catch (IOException e)
		{
			JOptionPane.showMessageDialog(this, "Couldn't save the theme: " + e.getMessage());
		}
	}

	private void openFolder()
	{
		try
		{
			Files.createDirectories(UiTheme.FOLDER);
			Desktop.getDesktop().open(UiTheme.FOLDER.toFile());
		}
		catch (IOException | UnsupportedOperationException e)
		{
			JOptionPane.showMessageDialog(this, "Themes are kept in " + UiTheme.FOLDER);
		}
	}
}
