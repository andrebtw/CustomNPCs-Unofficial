package noppes.npcs.clone;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/**
 * The 1.12.2 clone file text format (NBTJsonUtil): JSON-shaped, one value per line, tab indented, with SNBT number
 * suffixes ({@code 1b 2s 3 4L 5.5f 6.25d}) and typed arrays ({@code [B;1b] [I;1] [L;1L]}).
 *
 * <p>Like 1.12.2, an untyped list of ints, bytes or longs reads as the matching array, and a number without a suffix
 * is an int, or a double when it has a decimal point. Unlike 1.12.2, long arrays keep their values and an explicitly
 * typed empty array stays an array.
 */
public final class CloneText {

    private static final int MAX_DEPTH = 512;

    private CloneText() {}

    /** A malformed clone text. The message ends with the position as 1.12.2 {@code JsonFile.getCurrentPos} gave it. */
    public static class ParseException extends Exception {
        private static final long serialVersionUID = 1L;

        public ParseException(String message) {
            super(message);
        }
    }

    // ---- reading ----

    /** Parses a clone file's text; one leading byte order mark (U+FEFF, as some Windows editors write) is ignored. */
    public static CompoundTag parse(String text) throws ParseException {
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        Reader r = new Reader(text.trim());
        if (!r.text.startsWith("{") || !r.text.endsWith("}")) {
            throw r.error("Not properly incapsulated between \"{ }\"");
        }
        CompoundTag tag = r.readCompound(0);
        r.skipSpace();
        if (r.i < r.text.length()) {
            throw r.error("Unexpected text after the closing }");
        }
        return tag;
    }

    private static final class Reader {
        final String text;
        int i;

        Reader(String text) {
            this.text = text;
        }

        ParseException error(String message) {
            int pos = Math.min(i, text.length());
            int line = 1;
            int lineStart = 0;
            for (int k = 0; k < pos; k++) {
                char c = text.charAt(k);
                if (c == '\n' || (c == '\r' && !(k + 1 < text.length() && text.charAt(k + 1) == '\n'))) {
                    line++;
                    lineStart = k + 1;
                }
            }
            int lineEnd = lineStart;
            while (lineEnd < text.length() && text.charAt(lineEnd) != '\n' && text.charAt(lineEnd) != '\r') {
                lineEnd++;
            }
            return new ParseException(message + "; Error in Line: " + line + ", Pos: " + (pos - lineStart)
                    + ", Text: " + text.substring(lineStart, lineEnd).trim());
        }

        void skipSpace() {
            while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
                i++;
            }
        }

        boolean peek(char c) {
            skipSpace();
            return i < text.length() && text.charAt(i) == c;
        }

        void expect(char c) throws ParseException {
            if (!peek(c)) {
                throw error("Expected " + c);
            }
            i++;
        }

        CompoundTag readCompound(int depth) throws ParseException {
            if (depth > MAX_DEPTH) {
                throw error("Nested too deep");
            }
            expect('{');
            CompoundTag compound = new CompoundTag();
            while (!peek('}')) {
                String key = readKey();
                expect(':');
                compound.put(key, readValue(depth + 1));
                if (peek(',')) {
                    i++;
                } else if (!peek('}')) {
                    throw error("Expected , or }");
                }
            }
            i++;
            return compound;
        }

        String readKey() throws ParseException {
            skipSpace();
            if (i < text.length() && text.charAt(i) == '"') {
                return readQuoted();
            }
            int start = i;
            while (i < text.length() && text.charAt(i) != ':') {
                i++;
            }
            String key = text.substring(start, i).trim();
            if (key.isEmpty()) {
                i = start;
                throw error("Expected key after ,");
            }
            return key;
        }

        String readQuoted() throws ParseException {
            i++; // opening quote
            StringBuilder s = new StringBuilder();
            while (true) {
                if (i >= text.length()) {
                    throw error("Unterminated string");
                }
                char c = text.charAt(i++);
                if (c == '"') {
                    return s.toString();
                }
                if (c == '\\' && i < text.length() && (text.charAt(i) == '"' || text.charAt(i) == '\\')) {
                    c = text.charAt(i++);
                }
                s.append(c);
            }
        }

        Tag readValue(int depth) throws ParseException {
            if (depth > MAX_DEPTH) {
                throw error("Nested too deep");
            }
            skipSpace();
            if (i >= text.length()) {
                throw error("Expected a value");
            }
            char c = text.charAt(i);
            if (c == '{') {
                return readCompound(depth);
            }
            if (c == '[') {
                return readList(depth);
            }
            if (c == '"') {
                return StringTag.valueOf(readQuoted());
            }
            return readNumber();
        }

        Tag readList(int depth) throws ParseException {
            i++; // [
            char kind = 0;
            skipSpace();
            if (i + 1 < text.length() && text.charAt(i + 1) == ';') {
                char k = Character.toUpperCase(text.charAt(i));
                if (k == 'B' || k == 'I' || k == 'L') {
                    kind = k;
                    i += 2;
                }
            }
            List<Tag> values = new ArrayList<>();
            while (!peek(']')) {
                values.add(readValue(depth + 1));
                if (peek(',')) {
                    i++;
                } else if (!peek(']')) {
                    throw error("Expected ]");
                }
            }
            i++;
            return build(kind, values);
        }

        Tag build(char kind, List<Tag> values) throws ParseException {
            if (kind == 0 && !values.isEmpty()) {
                Tag first = values.get(0);
                if (first instanceof ByteTag) {
                    kind = 'B';
                } else if (first instanceof IntTag) {
                    kind = 'I';
                } else if (first instanceof LongTag) {
                    kind = 'L';
                }
                // 1.12.2 only inferred when the list was homogeneous; a mixed list stays a list
                for (Tag t : values) {
                    if (t.getId() != first.getId()) {
                        kind = 0;
                    }
                }
            }
            switch (kind) {
                case 'B' -> {
                    byte[] a = new byte[values.size()];
                    for (int k = 0; k < a.length; k++) {
                        if (!(values.get(k) instanceof ByteTag b)) {
                            throw error("Expected a byte in [B;]");
                        }
                        a[k] = b.byteValue();
                    }
                    return new ByteArrayTag(a);
                }
                case 'I' -> {
                    int[] a = new int[values.size()];
                    for (int k = 0; k < a.length; k++) {
                        if (!(values.get(k) instanceof IntTag n)) {
                            throw error("Expected an int in [I;]");
                        }
                        a[k] = n.intValue();
                    }
                    return new IntArrayTag(a);
                }
                case 'L' -> {
                    long[] a = new long[values.size()];
                    for (int k = 0; k < a.length; k++) {
                        if (!(values.get(k) instanceof LongTag n)) {
                            throw error("Expected a long in [L;]");
                        }
                        a[k] = n.longValue();
                    }
                    return new LongArrayTag(a);
                }
                default -> {
                    ListTag list = new ListTag();
                    list.addAll(values);
                    return list;
                }
            }
        }

        Tag readNumber() throws ParseException {
            int start = i;
            while (i < text.length() && ",]}".indexOf(text.charAt(i)) < 0) {
                i++;
            }
            String original = text.substring(start, i).trim();
            String s = original.toLowerCase();
            int errorAt = i;
            i = start;
            try {
                if (s.isEmpty()) {
                    throw error("Expected a value");
                }
                String body = s.substring(0, s.length() - 1);
                switch (s.charAt(s.length() - 1)) {
                    case 'd':
                        return DoubleTag.valueOf(Double.parseDouble(floatBody(original)));
                    case 'f':
                        return FloatTag.valueOf(Float.parseFloat(floatBody(original)));
                    case 'b':
                        return ByteTag.valueOf(Byte.parseByte(body));
                    case 's':
                        return ShortTag.valueOf(Short.parseShort(body));
                    case 'l':
                        return LongTag.valueOf(Long.parseLong(body));
                    default:
                        if (s.contains(".")) {
                            return DoubleTag.valueOf(Double.parseDouble(s));
                        }
                        return IntTag.valueOf(Integer.parseInt(s));
                }
            } catch (NumberFormatException ex) {
                throw error("Unable to convert: " + s + " to a number");
            } finally {
                i = errorAt;
            }
        }
    }

    /** The text before the f/d suffix, with its case kept so NaN and Infinity (which Java writes) read back. */
    private static String floatBody(String original) {
        return original.substring(0, original.length() - 1);
    }

    // ---- writing ----

    public static String write(CompoundTag tag) {
        StringBuilder out = new StringBuilder();
        writeValue(out, tag, 0);
        return out.append('\n').toString();
    }

    private static void indent(StringBuilder out, int tabs) {
        out.append("\t".repeat(tabs));
    }

    private static void writeValue(StringBuilder out, Tag tag, int tabs) {
        switch (tag) {
            case CompoundTag c -> {
                out.append("{\n");
                int n = 0;
                for (Map.Entry<String, Tag> e : c.entrySet()) {
                    indent(out, tabs + 1);
                    out.append('"').append(escape(e.getKey())).append("\": ");
                    writeValue(out, e.getValue(), tabs + 1);
                    out.append(++n < c.size() ? ",\n" : "\n");
                }
                indent(out, tabs);
                out.append('}');
            }
            case ListTag l -> {
                out.append("[\n");
                for (int k = 0; k < l.size(); k++) {
                    indent(out, tabs + 1);
                    writeValue(out, l.get(k), tabs + 1);
                    out.append(k + 1 < l.size() ? ",\n" : "\n");
                }
                indent(out, tabs);
                out.append(']');
            }
            case ByteArrayTag a -> {
                out.append("[B;");
                byte[] v = a.getAsByteArray();
                for (int k = 0; k < v.length; k++) {
                    out.append(k > 0 ? "," : "").append(v[k]).append('b');
                }
                out.append(']');
            }
            case IntArrayTag a -> {
                out.append("[I;");
                int[] v = a.getAsIntArray();
                for (int k = 0; k < v.length; k++) {
                    out.append(k > 0 ? "," : "").append(v[k]);
                }
                out.append(']');
            }
            case LongArrayTag a -> {
                out.append("[L;");
                long[] v = a.getAsLongArray();
                for (int k = 0; k < v.length; k++) {
                    out.append(k > 0 ? "," : "").append(v[k]).append('L');
                }
                out.append(']');
            }
            case StringTag s -> out.append('"').append(escape(s.value())).append('"');
            case ByteTag b -> out.append(b.byteValue()).append('b');
            case ShortTag s -> out.append(s.shortValue()).append('s');
            case IntTag n -> out.append(n.intValue());
            case LongTag n -> out.append(n.longValue()).append('L');
            case FloatTag f -> out.append(f.floatValue()).append('f');
            case DoubleTag d -> out.append(d.doubleValue()).append('d');
            default -> throw new IllegalArgumentException("Unsupported tag " + tag.getType().getName());
        }
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
