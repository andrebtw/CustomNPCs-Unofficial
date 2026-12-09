package noppes.npcs.clone;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import org.junit.jupiter.api.Test;

class CloneTextTest {

    @Test
    void parses_every_value_form() throws Exception {
        String text = """
                {
                	"b": 1b,
                	"s": 2s,
                	"i": 3,
                	"l": 4L,
                	"f": 5.5f,
                	"d": 6.25d,
                	"str": "a \\"q\\" b \\\\ c",
                	"comp": {
                		"x": 7
                	},
                	"list": [
                		{
                			"n": 1
                		},
                		{
                			"n": 2
                		}
                	],
                	"ba": [B;1b,2b],
                	"ia": [I;1,2],
                	"la": [L;3L,4L],
                	"inferredInts": [
                		5,
                		6
                	]
                }
                """;
        CompoundTag t = CloneText.parse(text);
        assertInstanceOf(ByteTag.class, t.get("b"));
        assertEquals((byte) 1, t.getByteOr("b", (byte) 0));
        assertInstanceOf(ShortTag.class, t.get("s"));
        assertEquals((short) 2, t.getShortOr("s", (short) 0));
        assertInstanceOf(IntTag.class, t.get("i"));
        assertEquals(3, t.getIntOr("i", 0));
        assertInstanceOf(LongTag.class, t.get("l"));
        assertEquals(4L, t.getLongOr("l", 0));
        assertInstanceOf(FloatTag.class, t.get("f"));
        assertEquals(5.5f, t.getFloatOr("f", 0));
        assertInstanceOf(DoubleTag.class, t.get("d"));
        assertEquals(6.25d, t.getDoubleOr("d", 0));
        assertInstanceOf(StringTag.class, t.get("str"));
        assertEquals("a \"q\" b \\ c", t.getStringOr("str", ""));
        assertEquals(7, t.getCompoundOrEmpty("comp").getIntOr("x", 0));
        ListTag list = t.getListOrEmpty("list");
        assertEquals(2, list.size());
        assertEquals(2, list.getCompoundOrEmpty(1).getIntOr("n", 0));
        assertArrayEquals(new byte[] {1, 2}, t.getByteArray("ba").orElseThrow());
        assertArrayEquals(new int[] {1, 2}, t.getIntArray("ia").orElseThrow());
        assertInstanceOf(LongArrayTag.class, t.get("la"));
        assertArrayEquals(new long[] {3, 4}, t.getLongArray("la").orElseThrow());
        // 1.12.2 infers an int list into an int array
        assertArrayEquals(new int[] {5, 6}, t.getIntArray("inferredInts").orElseThrow());
    }

    @Test
    void infers_byte_and_long_lists_into_arrays() throws Exception {
        CompoundTag t = CloneText.parse("{\"b\": [1b, 2b], \"l\": [3L, 4L], \"e\": [], \"c\": {}}");
        assertInstanceOf(ByteArrayTag.class, t.get("b"));
        assertInstanceOf(LongArrayTag.class, t.get("l"));
        assertEquals(new ListTag(), t.get("e"));
        assertEquals(new CompoundTag(), t.get("c"));
    }

    @Test
    void round_trips() throws Exception {
        CompoundTag t = new CompoundTag();
        t.putByte("b", (byte) -3);
        t.putShort("s", (short) 300);
        t.putInt("i", -70000);
        t.putLong("l", 1L << 40);
        t.putFloat("f", 1.5f);
        t.putDouble("d", 1.0e10);
        t.putString("str", "he said \"hi\" \\ back, {x}: [y]");
        t.putString("empty", "");
        t.putDouble("nan", Double.NaN);
        t.putFloat("inf", Float.POSITIVE_INFINITY);
        t.putByteArray("ba", new byte[] {1, 2, 3});
        t.putIntArray("ia", new int[] {4, 5});
        t.putLongArray("la", new long[] {6, 7});
        t.putByteArray("baEmpty", new byte[0]);
        t.putIntArray("iaEmpty", new int[0]);
        t.putLongArray("laEmpty", new long[0]);
        t.put("emptyList", new ListTag());
        t.put("emptyComp", new CompoundTag());
        CompoundTag inner = new CompoundTag();
        inner.putInt("n", 1);
        inner.put("deeper", new CompoundTag());
        ListTag compounds = new ListTag();
        compounds.add(inner);
        compounds.add(new CompoundTag());
        t.put("compounds", compounds);
        ListTag strings = new ListTag();
        strings.add(StringTag.valueOf("a"));
        strings.add(StringTag.valueOf("b\"c"));
        t.put("strings", strings);
        ListTag doubles = new ListTag();
        doubles.add(DoubleTag.valueOf(1.25));
        doubles.add(DoubleTag.valueOf(-2));
        t.put("doubles", doubles);
        ListTag nested = new ListTag();
        ListTag inside = new ListTag();
        inside.add(StringTag.valueOf("z"));
        nested.add(inside);
        t.put("nested", nested);

        String text = CloneText.write(t);
        assertEquals(t, CloneText.parse(text));
        assertTrue(text.contains("\t\"i\": -70000"), text);
    }

    @Test
    void reports_position_on_error() {
        CloneText.ParseException e = assertThrows(CloneText.ParseException.class, () -> CloneText.parse("{\"a\": 1,"));
        assertTrue(e.getMessage().contains("Line: 1"), e.getMessage());
    }

    @Test
    void reports_line_of_error_in_multiline_text() {
        CloneText.ParseException e = assertThrows(CloneText.ParseException.class,
                () -> CloneText.parse("{\n\t\"a\": 1,\n\t\"b\": 12x\n}"));
        assertTrue(e.getMessage().contains("Line: 3"), e.getMessage());
    }

    @Test
    void strips_one_leading_byte_order_mark() throws Exception {
        assertEquals(1, CloneText.parse("\uFEFF{\n\t\"a\": 1\n}").getIntOr("a", 0));
        assertThrows(CloneText.ParseException.class, () -> CloneText.parse("\uFEFF\uFEFF{\"a\": 1}"));
    }

    @Test
    void rejects_non_object() {
        assertThrows(CloneText.ParseException.class, () -> CloneText.parse("[1]"));
        assertThrows(CloneText.ParseException.class, () -> CloneText.parse(""));
    }

    @Test
    void rejects_malformed_text() {
        for (String bad : new String[] {"{\"a\" 1}", "{\"a\": }", "{\"a\": [1, 2}", "{\"a\": \"open}", "{\"a\": 1} x",
                "{\"a\": 1b2}", "{\"a\": 300b}"}) {
            assertThrows(CloneText.ParseException.class, () -> CloneText.parse(bad), bad);
        }
    }
}
