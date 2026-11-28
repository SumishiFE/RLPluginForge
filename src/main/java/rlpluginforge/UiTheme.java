package rlpluginforge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Color;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** A set of named colours. Users can save their own as JSON files. */
final class UiTheme
{
	/** Colour keys, with the names shown in the theme editor */
	static final Map<String, String> KEYS = new LinkedHashMap<>();

	static
	{
		String[] keys = {
			"window", "Window background", "panel", "Panels and editor", "border", "Borders",
			"text", "Text", "muted", "Muted text", "accent", "Accent", "selection", "Selection",
			"currentLine", "Current line", "keyword", "Keywords", "string", "Strings", "number", "Numbers",
			"comment", "Comments", "annotation", "Annotations", "method", "Method declarations", "field", "Fields and constants",
			"error", "Errors", "warning", "Warnings", "success", "Run and success",
			"folderIcon", "Folder icons", "javaIcon", "Java icons", "gradleIcon", "Gradle icons",
			"propertiesIcon", "Properties icons", "markdownIcon", "Markdown icons", "otherIcon", "Other file icons"
		};
		for (int i = 0; i < keys.length; i += 2)
		{
			KEYS.put(keys[i], keys[i + 1]);
		}
	}

	static final Path FOLDER = JavaLanguageService.HOME.resolve("themes");

	final String name;
	final boolean dark;
	private final Map<String, Color> colors;
	/** Pictures replacing the built in icons: kind of file to a PNG, relative to the themes folder */
	private final Map<String, String> icons;

	private UiTheme(String name, boolean dark, Map<String, Color> colors)
	{
		this(name, dark, colors, new LinkedHashMap<>());
	}

	private UiTheme(String name, boolean dark, Map<String, Color> colors, Map<String, String> icons)
	{
		this.name = name;
		this.dark = dark;
		this.colors = colors;
		this.icons = icons;
	}

	/** Path of the picture for a kind of file ("java", "folder", "gradle"...), or null */
	Path iconFile(String kind)
	{
		String path = icons.get(kind);
		return path == null ? null : FOLDER.resolve(path);
	}

	/** Colours are given in the order of {@link #KEYS} */
	private static UiTheme builtIn(String name, boolean dark, int... rgb)
	{
		Map<String, Color> colors = new LinkedHashMap<>();
		int i = 0;
		for (String key : KEYS.keySet())
		{
			colors.put(key, new Color(rgb[i++]));
		}
		return new UiTheme(name, dark, colors);
	}

	static List<UiTheme> builtIns()
	{
		List<UiTheme> list = new ArrayList<>();
		list.add(builtIn("Islands Dark", true,
			0x26282C, 0x191A1C, 0x35373C, 0xBCBEC4, 0x7A7E85, 0x3574F0, 0x2A4371, 0x1F2024,
			0xCF8E6D, 0x6AAB73, 0x2AACB8, 0x7A7E85, 0xB3AE60, 0x56A8F5, 0xC77DBB, 0xF75464, 0xD6AE58, 0x5FB865,
			0xBCBEC4, 0x548AF7, 0x5FB865, 0xD6AE58, 0x56A8F5, 0x8A8D94));
		list.add(builtIn("Darcula", true,
			0x2B2B2B, 0x3C3F41, 0x515151, 0xA9B7C6, 0x808080, 0x4B6EAF, 0x214283, 0x45484A,
			0xCC7832, 0x6A8759, 0x6897BB, 0x808080, 0xBBB529, 0xFFC66D, 0x9876AA, 0xFF6B68, 0xBBB529, 0x59A869,
			0xA9B7C6, 0x6897BB, 0x59A869, 0xBBB529, 0x6897BB, 0x808080));
		list.add(builtIn("Light", false,
			0xE9EAEE, 0xFFFFFF, 0xD3D5DB, 0x1F2024, 0x818594, 0x3574F0, 0xBFD3FC, 0xF5F8FE,
			0x0033B3, 0x067D17, 0x1750EB, 0x8C8C8C, 0x9E880D, 0x00627A, 0x871094, 0xDB3B4B, 0xA46704, 0x208A3C,
			0x6C707E, 0x3574F0, 0x208A3C, 0xA46704, 0x1750EB, 0x818594));
		list.add(builtIn("Old School", true,
			0x1E1A14, 0x2D2820, 0x4A4234, 0xE0D6BC, 0x97896B, 0xC8841E, 0x5A4620, 0x383126,
			0xFF981F, 0x9CCB5B, 0x00D8D8, 0x8A7D62, 0xD8C36A, 0xFFE45C, 0xD79BE8, 0xFF5A4A, 0xFFB83F, 0x4FD14F,
			0xD8C36A, 0xFF981F, 0x4FD14F, 0xFFE45C, 0x00D8D8, 0x97896B));
		list.add(builtIn("Midnight Purple", true,
			0x14111F, 0x1D1930, 0x352E52, 0xD6D0EA, 0x7C739C, 0x8B5CF6, 0x3D2F6B, 0x242040, 0xFF7AC6,
			0xA5E075, 0x7DCFFF, 0x6E6790, 0xE5C07B, 0x82AAFF, 0xC4A7FF, 0xFF5C7A, 0xFFC777, 0x5FD39B,
			0xB4A7E0, 0x8B5CF6, 0x5FD39B, 0xFFC777, 0x7DCFFF, 0x7C739C));
		list.add(builtIn("Nord Frost", true,
			0x2E3440, 0x3B4252, 0x4C566A, 0xD8DEE9, 0x7B88A1, 0x88C0D0, 0x4C5A74, 0x434C5E, 0x81A1C1,
			0xA3BE8C, 0xB48EAD, 0x616E88, 0xEBCB8B, 0x88C0D0, 0x8FBCBB, 0xBF616A, 0xEBCB8B, 0xA3BE8C,
			0xD8DEE9, 0x81A1C1, 0xA3BE8C, 0xEBCB8B, 0x88C0D0, 0x7B88A1));
		list.add(builtIn("Monokai", true,
			0x1E1F1C, 0x272822, 0x49483E, 0xF8F8F2, 0x88846F, 0xA6E22E, 0x49483E, 0x32332C, 0xF92672,
			0xE6DB74, 0xAE81FF, 0x75715E, 0x66D9EF, 0xA6E22E, 0xFD971F, 0xF92672, 0xE6DB74, 0xA6E22E,
			0xF8F8F2, 0x66D9EF, 0xA6E22E, 0xE6DB74, 0xAE81FF, 0x88846F));
		list.add(builtIn("Wilderness", true,
			0x150D0D, 0x1F1414, 0x45292A, 0xE8D5D0, 0x957672, 0xD9432F, 0x5C2420, 0x2A1B1B, 0xFF6B4A,
			0xD9B36C, 0xFF9E64, 0x8A6A66, 0xC98BDB, 0xFFC857, 0xF28FAD, 0xFF3B30, 0xFFB020, 0x8FBF5A,
			0xD9B36C, 0xD9432F, 0x8FBF5A, 0xFFC857, 0xF28FAD, 0x957672));
		list.add(builtIn("Solarized Light", false,
			0xEEE8D5, 0xFDF6E3, 0xD8D1BB, 0x586E75, 0x93A1A1, 0x268BD2, 0xDCE6E4, 0xF4EED9, 0x859900,
			0x2AA198, 0xD33682, 0x93A1A1, 0xB58900, 0x268BD2, 0x6C71C4, 0xDC322F, 0xB58900, 0x859900,
			0x657B83, 0x268BD2, 0x859900, 0xB58900, 0x6C71C4, 0x93A1A1));
		return list;
	}

	/** Built in themes followed by the user's. Unreadable files are skipped. */
	static List<UiTheme> all()
	{
		List<UiTheme> list = builtIns();
		if (Files.isDirectory(FOLDER))
		{
			try (Stream<Path> files = Files.list(FOLDER))
			{
				for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().collect(Collectors.toList()))
				{
					try
					{
						list.add(parse(Files.readString(file)));
					}
					catch (IOException | RuntimeException e)
					{
						System.err.println("Skipping theme " + file + ": " + e.getMessage());
					}
				}
			}
			catch (IOException e)
			{
				System.err.println("Can't list themes: " + e.getMessage());
			}
		}
		return list;
	}

	static UiTheme named(String name)
	{
		return all().stream().filter(t -> t.name.equals(name)).findFirst().orElse(builtIns().get(0));
	}

	/** Missing colours come from the first built in theme of the same brightness. */
	static UiTheme parse(String json)
	{
		JsonObject object = new JsonParser().parse(json).getAsJsonObject();
		boolean dark = !object.has("dark") || object.get("dark").getAsBoolean();
		UiTheme base = builtIns().get(dark ? 0 : 2);
		Map<String, Color> colors = new LinkedHashMap<>(base.colors);
		JsonObject given = object.getAsJsonObject("colors");
		for (String key : KEYS.keySet())
		{
			if (given.has(key))
			{
				colors.put(key, Color.decode(given.get(key).getAsString()));
			}
		}
		Map<String, String> icons = new LinkedHashMap<>();
		if (object.has("icons"))
		{
			object.getAsJsonObject("icons").entrySet()
				.forEach(e -> icons.put(e.getKey(), e.getValue().getAsString()));
		}
		return new UiTheme(object.get("name").getAsString(), dark, colors, icons);
	}

	String toJson()
	{
		Map<String, String> hex = new LinkedHashMap<>();
		colors.forEach((key, color) -> hex.put(key, hex(color)));
		Gson gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
		return gson.toJson(JavaLanguageService.map("name", name, "dark", dark, "colors", hex, "icons", icons));
	}

	void save() throws IOException
	{
		Files.createDirectories(FOLDER);
		Files.writeString(FOLDER.resolve(name.replaceAll("[^\\w -]", "_") + ".json"), toJson());
	}

	boolean isBuiltIn()
	{
		return builtIns().stream().anyMatch(t -> t.name.equals(name));
	}

	Color get(String key)
	{
		return colors.get(key);
	}

	UiTheme with(String key, Color color)
	{
		Map<String, Color> copy = new LinkedHashMap<>(colors);
		copy.put(key, color);
		return new UiTheme(name, dark, copy, icons);
	}

	UiTheme renamed(String newName)
	{
		return new UiTheme(newName, dark, new LinkedHashMap<>(colors), icons);
	}

	static String hex(Color color)
	{
		return String.format("#%06X", color.getRGB() & 0xFFFFFF);
	}

	@Override
	public String toString()
	{
		return name;
	}
}
