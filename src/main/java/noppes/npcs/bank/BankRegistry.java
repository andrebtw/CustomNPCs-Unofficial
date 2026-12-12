package noppes.npcs.bank;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.OptionalLong;
import java.util.TreeMap;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.slf4j.Logger;

/**
 * Server-wide banks (1.12.2 {@code BankController}). Saved on the overworld as {@code customnpcs_banks}:
 * {@code {Data:[bank], PublicData:[contents], LastBankId, Imported1122?}}. {@code Data} is the 1.12.2 {@code bank.dat}
 * shape. A removed bank keeps its public contents, and ids are never reused: {@code LastBankId} remembers the largest
 * id ever issued.
 */
public final class BankRegistry extends SavedData {

    public static final Codec<BankRegistry> CODEC = CompoundTag.CODEC.xmap(BankRegistry::fromTag, BankRegistry::toTag);
    public static final SavedDataType<BankRegistry> TYPE =
            new SavedDataType<>("customnpcs_banks", BankRegistry::new, CODEC);

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DEFAULT_NAME = "Default Bank";

    private final Map<Integer, Bank> banks = new TreeMap<>();
    private final Map<Integer, BankContents> publicData = new TreeMap<>();
    private int lastId = 0;
    private OptionalLong imported1122 = OptionalLong.empty();

    public BankRegistry() {
        banks.put(0, Bank.createDefault(0));
    }

    public static BankRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    @Nullable
    public Bank bank(int id) {
        return banks.get(id);
    }

    public Collection<Bank> banks() {
        return Collections.unmodifiableCollection(banks.values());
    }

    /**
     * Stores a bank and returns it. A negative id gets the largest id ever used plus one; a name another bank has
     * gets {@code _} appended until free, an empty one becomes {@code Default Bank} (1.12.2).
     */
    public Bank save(Bank bank) {
        if (bank.id() < 0) { bank.setId(nextId()); }
        String name = bank.name().isEmpty() ? DEFAULT_NAME : bank.name();
        while (takenByOther(name, bank.id())) { name = name + "_"; }
        bank.setName(name);
        lastId = Math.max(lastId, bank.id());
        banks.put(bank.id(), bank);
        setDirty();
        return bank;
    }

    /** Removes a bank definition. Its public contents stay, so nothing is lost if the bank returns. */
    public boolean remove(int id) {
        if (banks.remove(id) == null) { return false; }
        setDirty();
        return true;
    }

    /** The contents of a public bank, created empty on first use. */
    public BankContents publicContents(int bankId) {
        BankContents contents = publicData.get(bankId);
        if (contents == null) {
            contents = new BankContents(bankId);
            publicData.put(bankId, contents);
            setDirty();
        }
        return contents;
    }

    /** Replaces the public contents of one bank, as the 1.12.2 import of {@code banks/<id>.dat} does. */
    public void replacePublicContents(BankContents contents) {
        publicData.put(contents.bankId(), contents);
        setDirty();
    }

    /** True while nothing was changed: only the untouched default bank 0 and no public contents. */
    public boolean holdsOnlyDefaults() {
        if (banks.size() != 1 || !publicData.isEmpty() || lastId > 0) { return false; }
        Bank only = banks.get(0);
        return only != null && only.save().equals(Bank.createDefault(0).save());
    }

    public OptionalLong imported1122() {
        return imported1122;
    }

    public void markImported(long stamp) {
        imported1122 = OptionalLong.of(stamp);
        setDirty();
    }

    /**
     * Replaces every bank with those of a {@code bank.dat} compound ({@code Data}), keeping each as loaded. Public
     * contents are replaced only when the compound has {@code PublicData}. The id counter never goes down. Leaves the
     * {@code Imported1122} marker alone.
     */
    public void replaceContent(CompoundTag tag) {
        BankRegistry loaded = fromTag(tag);
        banks.clear();
        banks.putAll(loaded.banks);
        if (tag.contains("PublicData")) {
            publicData.clear();
            publicData.putAll(loaded.publicData);
        }
        lastId = Math.max(lastId, loaded.lastId);
        setDirty();
    }

    private boolean takenByOther(String name, int ownId) {
        for (Bank other : banks.values()) {
            if (other.id() != ownId && other.name().equals(name)) { return true; }
        }
        return false;
    }

    private int nextId() {
        int max = lastId;
        for (int id : banks.keySet()) { max = Math.max(max, id); }
        for (int id : publicData.keySet()) { max = Math.max(max, id); }
        return max + 1;
    }

    private static BankRegistry fromTag(CompoundTag tag) {
        BankRegistry reg = new BankRegistry();
        reg.lastId = tag.getIntOr("LastBankId", 0);
        if (tag.contains("Imported1122")) { reg.imported1122 = OptionalLong.of(tag.getLongOr("Imported1122", 0L)); }
        ListTag list = tag.getListOrEmpty("Data");
        if (!list.isEmpty()) { reg.banks.clear(); }
        for (Tag t : list) {
            if (!(t instanceof CompoundTag entry)) { continue; }
            Bank bank = Bank.load(entry);
            if (bank.id() < 0) { bank.setId(reg.nextId()); }
            if (reg.banks.containsKey(bank.id())) {
                LOGGER.warn("Duplicate bank id {} ignored", bank.id());
                continue;
            }
            reg.banks.put(bank.id(), bank);
            reg.lastId = Math.max(reg.lastId, bank.id());
        }
        for (Tag t : tag.getListOrEmpty("PublicData")) {
            if (!(t instanceof CompoundTag entry)) { continue; }
            BankContents contents = new BankContents(entry);
            reg.publicData.put(contents.bankId(), contents);
            reg.lastId = Math.max(reg.lastId, contents.bankId());
        }
        reg.setDirty(false);
        return reg;
    }

    private static CompoundTag toTag(BankRegistry reg) {
        CompoundTag tag = new CompoundTag();
        ListTag banks = new ListTag();
        for (Bank bank : reg.banks.values()) { banks.add(bank.save()); }
        tag.put("Data", banks);
        ListTag contents = new ListTag();
        for (BankContents c : reg.publicData.values()) { contents.add(c.save()); }
        tag.put("PublicData", contents);
        tag.putInt("LastBankId", reg.lastId);
        reg.imported1122.ifPresent(v -> tag.putLong("Imported1122", v));
        return tag;
    }
}
