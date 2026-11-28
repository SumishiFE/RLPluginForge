package rlpluginforge;

import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.Icon;
import javax.swing.JButton;

/** Pieces of the title bar toolbar */
final class Header
{
	static JButton button(String label, Icon icon, String tip)
	{
		JButton button = new JButton(label, icon);
		button.putClientProperty("JButton.buttonType", "toolBarButton");
		button.setToolTipText(tip);
		button.setFocusable(false);
		button.setIconTextGap(8);
		return button;
	}

	/** The coloured square with a project's initials, as IntelliJ shows */
	static Icon badge(String name)
	{
		String[] words = name.split("[^A-Za-z0-9]+|(?<=[a-z])(?=[A-Z])");
		StringBuilder initials = new StringBuilder();
		for (String word : words)
		{
			if (!word.isEmpty() && initials.length() < 2)
			{
				initials.append(Character.toUpperCase(word.charAt(0)));
			}
		}
		Color color = Color.getHSBColor((name.hashCode() & 0xFF) / 255f, 0.55f, 0.75f);
		return new Icon()
		{
			@Override
			public void paintIcon(Component c, Graphics graphics, int x, int y)
			{
				Graphics2D g = (Graphics2D) graphics.create();
				g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
				g.setColor(color);
				g.fillRoundRect(x, y, 20, 20, 7, 7);
				g.setColor(Color.WHITE);
				g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
				int width = g.getFontMetrics().stringWidth(initials.toString());
				g.drawString(initials.toString(), x + (20 - width) / 2f, y + 14);
				g.dispose();
			}

			@Override
			public int getIconWidth()
			{
				return 20;
			}

			@Override
			public int getIconHeight()
			{
				return 20;
			}
		};
	}
}
