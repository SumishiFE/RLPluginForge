package rlpluginforge;

import java.awt.BorderLayout;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.Arrays;
import java.util.Comparator;
import java.util.function.Consumer;
import javax.swing.AbstractAction;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.event.TreeExpansionEvent;
import javax.swing.event.TreeWillExpandListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;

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
			File[] files = file.listFiles(f -> !f.getName().equals(".git") && !f.getName().equals(".gradle")
				&& !f.getName().equals(".idea") && !f.getName().equals("build")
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
	private final Consumer<File> opener;
	private FileActions actions;
	private File shown;

	ProjectTree(Consumer<File> opener)
	{
		super(new BorderLayout());
		this.opener = opener;
		add(new JScrollPane(tree));
		tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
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
				if (e.getClickCount() == 2 && e.getButton() == MouseEvent.BUTTON1 && path != null)
				{
					open(((Node) path.getLastPathComponent()).file);
				}
			}

			// Which of these brings up menus depends on the system
			@Override
			public void mousePressed(MouseEvent e)
			{
				popup(e);
			}

			@Override
			public void mouseReleased(MouseEvent e)
			{
				popup(e);
			}
		});

		int control = InputEvent.CTRL_DOWN_MASK;
		key(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open", this::open);
		key(KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0), "rename", f -> actions.rename(f));
		key(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0), "delete", f -> actions.delete(f));
		key(KeyStroke.getKeyStroke(KeyEvent.VK_C, control), "copy", f -> actions.copy(f, false));
		key(KeyStroke.getKeyStroke(KeyEvent.VK_X, control), "cut", f -> actions.copy(f, true));
		key(KeyStroke.getKeyStroke(KeyEvent.VK_V, control), "paste", f -> actions.paste(folderFor(f)));
	}

	void setActions(FileActions actions)
	{
		this.actions = actions;
	}

	private void open(File file)
	{
		if (file.isFile())
		{
			opener.accept(file);
		}
	}

	/** New and pasted files go in the selected folder, or beside the selected file */
	private static File folderFor(File file)
	{
		return file.isDirectory() ? file : file.getParentFile();
	}

	private void key(KeyStroke stroke, String name, Consumer<File> action)
	{
		tree.getInputMap().put(stroke, name);
		tree.getActionMap().put(name, new AbstractAction()
		{
			@Override
			public void actionPerformed(ActionEvent e)
			{
				TreePath path = tree.getSelectionPath();
				if (path != null && actions != null)
				{
					action.accept(((Node) path.getLastPathComponent()).file);
				}
			}
		});
	}

	private void popup(MouseEvent e)
	{
		if (!e.isPopupTrigger() || actions == null || tree.getModel().getRoot() == null)
		{
			return;
		}
		// Right clicking selects what's under the mouse. Below the last row means the project itself.
		int row = tree.getClosestRowForLocation(e.getX(), e.getY());
		java.awt.Rectangle bounds = tree.getRowBounds(row);
		if (bounds == null || e.getY() > bounds.y + bounds.height)
		{
			row = 0;
		}
		tree.setSelectionRow(row);
		tree.requestFocusInWindow();
		menu(((Node) tree.getPathForRow(row).getLastPathComponent()).file).show(tree, e.getX(), e.getY());
	}

	JPopupMenu menu(File file)
	{
		File folder = folderFor(file);
		boolean root = actions.isProjectRoot(file);
		boolean inJava = (folder.getPath() + File.separator).contains(File.separator + "java" + File.separator);

		JMenu create = new JMenu("New");
		create.add(item("Java Class", Icons.file("a.java"), null, () -> actions.newJava(folder, "class")));
		create.add(item("Java Interface", null, null, () -> actions.newJava(folder, "interface")));
		create.add(item("Java Enum", null, null, () -> actions.newJava(folder, "enum")));
		create.addSeparator();
		create.add(item("File", null, null, () -> actions.newFile(folder)));
		if (inJava)
		{
			create.add(item("Package", Icons.FOLDER, null, () -> actions.newFolder(folder, true)));
		}
		create.add(item("Folder", Icons.FOLDER, null, () -> actions.newFolder(folder, false)));

		JPopupMenu menu = new JPopupMenu();
		menu.add(create);
		menu.addSeparator();
		if (file.isFile())
		{
			menu.add(item("Open", null, "ENTER", () -> open(file)));
		}
		JMenuItem cut = item("Cut", null, "control X", () -> actions.copy(file, true));
		cut.setEnabled(!root);
		menu.add(cut);
		menu.add(item("Copy", null, "control C", () -> actions.copy(file, false)));
		menu.add(item("Paste", null, "control V", () -> actions.paste(folder)));
		menu.add(item("Copy Path", null, null, () -> actions.copyPath(file)));
		menu.addSeparator();
		JMenuItem rename = item("Rename...", null, "F2", () -> actions.rename(file));
		rename.setEnabled(!root);
		menu.add(rename);
		JMenuItem delete = item("Delete...", null, "DELETE", () -> actions.delete(file));
		delete.setEnabled(!root);
		menu.add(delete);
		menu.addSeparator();
		menu.add(item("Show in File Explorer", null, null, () -> actions.showInExplorer(file)));
		menu.add(item("Refresh", null, null, () -> setRoot(shown)));
		return menu;
	}

	private static JMenuItem item(String label, javax.swing.Icon icon, String shortcut, Runnable action)
	{
		JMenuItem item = new JMenuItem(label, icon);
		if (shortcut != null)
		{
			item.setAccelerator(KeyStroke.getKeyStroke(shortcut));
		}
		item.addActionListener(e -> action.run());
		return item;
	}

	/** Opens the folders leading to a file and selects it */
	void reveal(File target)
	{
		if (!(tree.getModel().getRoot() instanceof Node))
		{
			return;
		}
		Node node = (Node) tree.getModel().getRoot();
		TreePath path = new TreePath(node);
		while (!node.file.equals(target))
		{
			tree.expandPath(path);
			Node next = null;
			for (int i = 0; i < node.getChildCount(); i++)
			{
				Node child = (Node) node.getChildAt(i);
				// A joined package row stands for the folders above it too
				if (target.toPath().startsWith(child.file.toPath())
					|| child.file.toPath().startsWith(target.toPath()))
				{
					next = child;
				}
			}
			if (next == null || next.file.toPath().startsWith(target.toPath()))
			{
				node = next == null ? node : next;
				path = next == null ? path : path.pathByAddingChild(next);
				break;
			}
			node = next;
			path = path.pathByAddingChild(node);
		}
		tree.setSelectionPath(path);
		tree.scrollPathToVisible(path);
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

	/** Shows a project, or rereads it, keeping folders open */
	void setRoot(File dir)
	{
		java.util.List<File> open = new java.util.ArrayList<>();
		if (dir.equals(shown))
		{
			for (int i = 0; i < tree.getRowCount(); i++)
			{
				if (tree.isExpanded(i))
				{
					open.add(((Node) tree.getPathForRow(i).getLastPathComponent()).file);
				}
			}
		}
		shown = dir;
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
