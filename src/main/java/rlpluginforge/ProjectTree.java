package rlpluginforge;

import java.awt.BorderLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.Arrays;
import java.util.Comparator;
import java.util.function.Consumer;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.event.TreeExpansionEvent;
import javax.swing.event.TreeWillExpandListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;

final class ProjectTree extends JPanel
{
	private static final class Node extends DefaultMutableTreeNode
	{
		private final File file;
		private boolean loaded;

		Node(File file)
		{
			super(file.getName());
			this.file = file;
		}

		/** Joins folders which only hold one folder, inside a Java source root */
		static Node compact(File file)
		{
			StringBuilder name = new StringBuilder(file.getName());
			boolean inJava = file.getPath().contains(File.separator + "java" + File.separator);
			while (inJava && file.isDirectory())
			{
				File[] children = file.listFiles();
				if (children == null || children.length != 1 || !children[0].isDirectory())
				{
					break;
				}
				file = children[0];
				name.append('.').append(file.getName());
			}
			Node node = new Node(file);
			node.setUserObject(name.toString());
			return node;
		}

		@Override
		public boolean isLeaf()
		{
			return !file.isDirectory();
		}

		void load()
		{
			removeAllChildren();
			File[] files = file.listFiles(f -> !f.getName().startsWith(".") && !f.getName().equals("build")
				// Written by the language server
				&& !(f.getName().equals("bin") && new File(file, "build.gradle").isFile()));
			if (files != null)
			{
				Arrays.sort(files, Comparator.<File, Boolean>comparing(f -> !f.isDirectory())
					.thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER));
				for (File f : files)
				{
					add(Node.compact(f));
				}
			}
			loaded = true;
		}
	}

	private final JTree tree = new JTree(new DefaultTreeModel(null));

	ProjectTree(Consumer<File> opener)
	{
		super(new BorderLayout());
		add(new JScrollPane(tree));
		tree.setCellRenderer(new javax.swing.tree.DefaultTreeCellRenderer()
		{
			@Override
			public java.awt.Component getTreeCellRendererComponent(JTree t, Object value, boolean selected,
				boolean expanded, boolean leaf, int row, boolean focus)
			{
				super.getTreeCellRendererComponent(t, value, selected, expanded, leaf, row, focus);
				if (value instanceof Node)
				{
					Node node = (Node) value;
					setIcon(node.file.isDirectory() ? Icons.FOLDER : Icons.file(node.file.getName()));
				}
				return this;
			}
		});

		tree.addTreeWillExpandListener(new TreeWillExpandListener()
		{
			@Override
			public void treeWillExpand(TreeExpansionEvent event)
			{
				Node node = (Node) event.getPath().getLastPathComponent();
				if (!node.loaded)
				{
					node.load();
					((DefaultTreeModel) tree.getModel()).nodeStructureChanged(node);
				}
			}

			@Override
			public void treeWillCollapse(TreeExpansionEvent event)
			{
			}
		});

		tree.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				TreePath path = tree.getPathForLocation(e.getX(), e.getY());
				if (e.getClickCount() == 2 && path != null)
				{
					Node node = (Node) path.getLastPathComponent();
					if (node.file.isFile())
					{
						opener.accept(node.file);
					}
				}
			}
		});
	}

	/** On first showing, open the way down to src/main/java and its packages */
	private void expandSources(File project)
	{
		java.nio.file.Path java = project.toPath().resolve("src").resolve("main").resolve("java");
		tree.expandRow(0);
		for (int i = 1; i < tree.getRowCount(); i++)
		{
			java.nio.file.Path folder = ((Node) tree.getPathForRow(i).getLastPathComponent()).file.toPath();
			if (folder.toFile().isDirectory() && (java.startsWith(folder) || folder.startsWith(java)))
			{
				tree.expandRow(i);
			}
		}
	}

	void setRoot(File dir)
	{
		java.util.List<File> open = new java.util.ArrayList<>();
		for (int i = 0; i < tree.getRowCount(); i++)
		{
			if (tree.isExpanded(i))
			{
				open.add(((Node) tree.getPathForRow(i).getLastPathComponent()).file);
			}
		}
		Node root = new Node(dir);
		root.load();
		tree.setModel(new DefaultTreeModel(root));
		if (open.isEmpty())
		{
			expandSources(dir);
			return;
		}
		// Rows grow as folders expand, so this reaches nested ones too
		for (int i = 0; i < tree.getRowCount(); i++)
		{
			if (open.contains(((Node) tree.getPathForRow(i).getLastPathComponent()).file))
			{
				tree.expandRow(i);
			}
		}
	}
}
