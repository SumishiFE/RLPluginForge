package rlpluginforge;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import javax.imageio.ImageIO;
import java.util.function.Consumer;
import javax.swing.Icon;

/** Small icons drawn in code, on a 16x16 grid. */
final class Icons
{
	static final Icon RUN = icon(g ->
	{
		g.setColor(Style.GREEN);
		Path2D p = new Path2D.Float();
		p.moveTo(4, 2.5);
		p.lineTo(13.5, 8);
		p.lineTo(4, 13.5);
		p.closePath();
		g.fill(p);
	});

	static final Icon STOP = icon(g ->
	{
		g.setColor(Style.ERROR);
		g.fillRoundRect(3, 3, 10, 10, 3, 3);
	});

	static final Icon BUILD = icon(g ->
	{
		g.setColor(Style.TEXT);
		g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.drawLine(3, 13, 9, 7);
		g.setStroke(new BasicStroke(4f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
		g.drawLine(7, 3, 13, 9);
	});

	static final Icon FOLDER = themed("folder", "folderIcon", icon(g ->
	{
		g.setColor(Style.theme().get("folderIcon"));
		g.setStroke(new BasicStroke(1.2f));
		Path2D p = new Path2D.Float();
		p.moveTo(1.5, 13);
		p.lineTo(1.5, 3);
		p.lineTo(6, 3);
		p.lineTo(8, 5);
		p.lineTo(14.5, 5);
		p.lineTo(14.5, 13);
		p.closePath();
		g.draw(p);
	}));

	static final Icon SAVE = icon(g ->
	{
		g.setColor(Style.TEXT);
		g.setStroke(new BasicStroke(1.2f));
		g.drawRoundRect(2, 2, 12, 12, 2, 2);
		g.drawRect(5, 9, 6, 5);
		g.drawLine(5, 2, 5, 5);
		g.drawLine(5, 5, 10, 5);
		g.drawLine(10, 5, 10, 2);
	});

	static final Icon PROJECT = FOLDER;

	static final Icon RELOAD = icon(g ->
	{
		g.setColor(Style.GREEN);
		g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.drawArc(3, 3, 10, 10, 60, 280);
		g.drawLine(11, 1, 11, 5);
		g.drawLine(11, 5, 7, 5);
	});

	static final Icon PROBLEMS = icon(g ->
	{
		g.setColor(Style.TEXT);
		g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.drawOval(2, 2, 12, 12);
		g.drawLine(8, 5, 8, 8);
		g.drawLine(8, 11, 8, 11);
	});

	static final Icon COMMIT = icon(g ->
	{
		g.setColor(Style.TEXT);
		g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.drawOval(5, 5, 6, 6);
		g.drawLine(1, 8, 4, 8);
		g.drawLine(12, 8, 15, 8);
	});

	static final Icon CHECKLIST = icon(g ->
	{
		g.setColor(Style.TEXT);
		g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.drawRoundRect(3, 2, 10, 13, 3, 3);
		g.drawLine(6, 2, 10, 2);
		g.drawLine(5, 8, 7, 10);
		g.drawLine(7, 10, 11, 6);
	});

	static final Icon BRANCH = icon(g ->
	{
		g.setColor(Style.TEXT);
		g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.drawOval(3, 2, 3, 3);
		g.drawOval(3, 11, 3, 3);
		g.drawOval(10, 3, 3, 3);
		g.drawLine(4, 6, 4, 10);
		g.drawLine(11, 7, 5, 10);
	});


	static final Icon MENU = icon(g ->
	{
		g.setColor(Style.TEXT);
		g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int y = 4; y <= 12; y += 4)
		{
			g.drawLine(2, y, 14, y);
		}
	});

	static final Icon HIDE = icon(g ->
	{
		g.setColor(Style.MUTED);
		g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.drawLine(4, 8, 12, 8);
	});

	static final Icon GEAR = icon(g ->
	{
		g.setColor(Style.TEXT);
		g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.drawOval(5, 5, 6, 6);
		for (int i = 0; i < 8; i++)
		{
			double a = Math.PI * i / 4;
			g.drawLine((int) Math.round(8 + 5 * Math.cos(a)), (int) Math.round(8 + 5 * Math.sin(a)),
				(int) Math.round(8 + 7 * Math.cos(a)), (int) Math.round(8 + 7 * Math.sin(a)));
		}
	});

	static final Icon IDS_PLAIN = icon(g ->
	{
		g.setColor(new Color(0xFF981F));
		g.fillOval(2, 2, 12, 12);
		g.setColor(new Color(0x3A2A10));
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 8));
		g.drawString("RL", 3, 11);
	});

	static final Icon IDS = badge("ID", new Color(0xD6AE58));
	static final Icon AGENT = icon(g ->
	{
		g.setColor(new Color(0xB589EC));
		g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.drawRoundRect(2, 5, 12, 9, 4, 4);
		g.drawLine(8, 2, 8, 5);
		g.fillOval(5, 8, 2, 2);
		g.fillOval(9, 8, 2, 2);
	});
	static final Icon CONSOLE = icon(g ->
	{
		g.setColor(Style.TEXT);
		g.setStroke(new BasicStroke(1.3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.drawRoundRect(1, 2, 14, 12, 3, 3);
		g.drawLine(4, 6, 6, 8);
		g.drawLine(6, 8, 4, 10);
		g.drawLine(8, 11, 11, 11);
	});

	static Icon file(String name)
	{
		if (name.endsWith(".java"))
		{
			return fileBadge("java", "C", "javaIcon");
		}
		if (name.endsWith(".gradle") || name.startsWith("gradlew"))
		{
			return fileBadge("gradle", "G", "gradleIcon");
		}
		if (name.endsWith(".properties"))
		{
			return fileBadge("properties", "P", "propertiesIcon");
		}
		if (name.endsWith(".md"))
		{
			return fileBadge("markdown", "M", "markdownIcon");
		}
		return fileBadge("other", "", "otherIcon");
	}

	private static Icon fileBadge(String kind, String letter, String colorKey)
	{
		return themed(kind, colorKey,
			icon((c, g) -> badge(letter, Style.theme().get(colorKey)).paintIcon(c, g, 0, 0)));
	}

	private static final Map<Path, Optional<BufferedImage>> pictures = new HashMap<>();

	/** The theme's own picture for this kind of file if it has one, otherwise the drawn icon */
	private static Icon themed(String kind, String colorKey, Icon drawn)
	{
		return icon((c, g) ->
		{
			Path path = Style.theme().iconFile(kind);
			Optional<BufferedImage> picture = path == null ? Optional.empty()
				: pictures.computeIfAbsent(path, Icons::load);
			if (picture.isPresent())
			{
				g.drawImage(picture.get(), 0, 0, 16, 16, null);
			}
			else
			{
				drawn.paintIcon(c, g, 0, 0);
			}
		});
	}

	private static Optional<BufferedImage> load(Path path)
	{
		try
		{
			return Optional.ofNullable(ImageIO.read(path.toFile()));
		}
		catch (IOException e)
		{
			return Optional.empty();
		}
	}

	/** Icon for a completion item kind from the language server */
	static Icon completion(int kind)
	{
		switch (kind)
		{
			case 2:
			case 3:
			case 4:
				return badge("m", new Color(0xF2799B));
			case 5:
			case 10:
				return badge("f", new Color(0xD6AE58));
			case 6:
				return badge("v", new Color(0xB589EC));
			case 7:
				return badge("C", new Color(0x548AF7));
			case 8:
				return badge("I", new Color(0x5FB865));
			case 9:
				return badge("p", Style.MUTED);
			case 13:
				return badge("E", new Color(0x548AF7));
			case 21:
				return badge("c", new Color(0x2AACB8));
			default:
				return badge("", Style.MUTED);
		}
	}

	private static Icon badge(String letter, Color color)
	{
		return icon(g ->
		{
			g.setColor(color);
			g.setStroke(new BasicStroke(1.2f));
			g.drawRoundRect(1, 1, 13, 13, 5, 5);
			g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, letter.length() > 1 ? 8 : 10));
			var metrics = g.getFontMetrics();
			g.drawString(letter, 8 - metrics.stringWidth(letter) / 2f, 8 + metrics.getAscent() / 2f - 1);
		});
	}

	private static Icon icon(Consumer<Graphics2D> painter)
	{
		return icon((c, g) -> painter.accept(g));
	}

	private static Icon icon(BiConsumer<Component, Graphics2D> painter)
	{
		return new Icon()
		{
			@Override
			public void paintIcon(Component c, Graphics graphics, int x, int y)
			{
				Graphics2D g = (Graphics2D) graphics.create();
				g.translate(x, y);
				g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
				g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
				if (c != null && !c.isEnabled())
				{
					g.setComposite(java.awt.AlphaComposite.SrcOver.derive(0.35f));
				}
				painter.accept(c, g);
				g.dispose();
			}

			@Override
			public int getIconWidth()
			{
				return 16;
			}

			@Override
			public int getIconHeight()
			{
				return 16;
			}
		};
	}
}
