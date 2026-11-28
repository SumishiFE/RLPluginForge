package rlpluginforge;

import java.io.File;
import javax.swing.SwingUtilities;

public final class Main
{
	public static void main(String[] args)
	{
		SwingUtilities.invokeLater(() ->
		{
			Style.install();
			IdeFrame frame = new IdeFrame();
			java.net.URL icon = Main.class.getResource("/rlpluginforge/icon.png");
			if (icon != null)
			{
				frame.setIconImage(new javax.swing.ImageIcon(icon).getImage());
			}
			frame.setVisible(true);
			if (args.length > 0)
			{
				frame.openProject(new File(args[0]));
			}
			else
			{
				frame.openLastProject();
			}
		});
	}
}
