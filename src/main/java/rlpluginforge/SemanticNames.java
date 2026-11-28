package rlpluginforge;

import com.google.gson.JsonArray;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.text.JTextComponent;
import org.fife.ui.rsyntaxtextarea.TokenTypes;

/** Turns the language server's semantic tokens into styles by document offset. */
final class SemanticNames
{
	/**
	 * @param data groups of five numbers: lines down, characters along, length, type and modifier bits, as the
	 *             Language Server Protocol sends them
	 */
	static Map<Integer, Integer> decode(JsonArray data, List<String> types, List<String> modifiers,
		JTextComponent area)
	{
		Map<Integer, Integer> result = new HashMap<>();
		int line = 0;
		int column = 0;
		for (int i = 0; i + 4 < data.size(); i += 5)
		{
			int down = data.get(i).getAsInt();
			line += down;
			column = down == 0 ? column + data.get(i + 1).getAsInt() : data.get(i + 1).getAsInt();
			int type = data.get(i + 3).getAsInt();
			int bits = data.get(i + 4).getAsInt();
			if (type >= types.size())
			{
				continue;
			}
			Integer style = style(types.get(type), has(bits, modifiers, "static"),
				has(bits, modifiers, "readonly") || has(bits, modifiers, "final"),
				has(bits, modifiers, "declaration"));
			if (style != null)
			{
				result.put(Completions.offset(area, line, column), style);
			}
		}
		return result;
	}

	private static Integer style(String type, boolean isStatic, boolean isFinal, boolean declaration)
	{
		switch (type)
		{
			case "enumMember":
				return JavaDocument.CONSTANT;
			case "property":
				// Static fields are italic whether or not they're final
				return isStatic ? JavaDocument.CONSTANT : JavaDocument.FIELD;
			case "method":
				if (declaration)
				{
					return JavaDocument.DECLARATION;
				}
				return isStatic ? JavaDocument.STATIC_CALL : TokenTypes.IDENTIFIER;
			case "annotation":
			case "annotationMember":
				return TokenTypes.ANNOTATION;
			case "keyword":
			case "modifier":
				return null;
			default:
				return TokenTypes.IDENTIFIER;
		}
	}

	private static boolean has(int bits, List<String> modifiers, String name)
	{
		int index = modifiers.indexOf(name);
		return index >= 0 && (bits & 1 << index) != 0;
	}
}
