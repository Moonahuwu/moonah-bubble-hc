package moonahmc.saprocelestial.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What's saved about the fight, on the arena world: whether one is going, which phase and how much health (so the boss
 * comes back the same after a restart: the boss itself isn't saved), how each past fight ended (overworld portals ask),
 * and where the bedrock exit rings are.
 */
public final class ArenaState extends SavedData {
	public static final byte RUNNING = 0, WON = 1, LOST = 2;

	/** Goes up by one for every fight. A portal remembers which fight it led to. */
	public int fightId;
	public boolean active;
	public int phase = 1;
	/** 0..1 */
	public float hp = 1;
	public double bossX, bossY, bossZ;
	/** The middle of the fight: the boss holds itself around here. */
	public double anchorX, anchorY, anchorZ;
	/** Seconds this fight has been going (for the hall of fame line at the end). */
	public int seconds;
	public final Map<Integer, Byte> results = new HashMap<>();
	public final List<BlockPos> exitRings = new ArrayList<>();

	public static ArenaState get(ServerLevel arena) {
		return arena.getDataStorage().computeIfAbsent(new Factory<>(ArenaState::new, ArenaState::load, null), "saprocelestial_arena");
	}

	/** How that fight ended, or RUNNING if it's still going (or this is the current one). */
	public byte result(int fight) {
		return results.getOrDefault(fight, RUNNING);
	}

	private static ArenaState load(CompoundTag tag, HolderLookup.Provider registries) {
		ArenaState s = new ArenaState();
		s.fightId = tag.getInt("fightId");
		s.active = tag.getBoolean("active");
		s.phase = Math.max(1, Math.min(7, tag.getInt("phase")));
		s.hp = tag.contains("hp") ? tag.getFloat("hp") : 1;
		s.bossX = tag.getDouble("bossX");
		s.bossY = tag.getDouble("bossY");
		s.bossZ = tag.getDouble("bossZ");
		s.anchorX = tag.getDouble("anchorX");
		s.anchorY = tag.getDouble("anchorY");
		s.anchorZ = tag.getDouble("anchorZ");
		s.seconds = tag.getInt("seconds");
		CompoundTag r = tag.getCompound("results");
		for (String k : r.getAllKeys()) {
			try {
				s.results.put(Integer.parseInt(k), r.getByte(k));
			} catch (NumberFormatException ignored) {
			}
		}
		ListTag rings = tag.getList("exitRings", Tag.TAG_COMPOUND);
		for (int i = 0; i < rings.size(); i++) {
			CompoundTag c = rings.getCompound(i);
			s.exitRings.add(new BlockPos(c.getInt("x"), c.getInt("y"), c.getInt("z")));
		}
		return s;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putInt("fightId", fightId);
		tag.putBoolean("active", active);
		tag.putInt("phase", phase);
		tag.putFloat("hp", hp);
		tag.putDouble("bossX", bossX);
		tag.putDouble("bossY", bossY);
		tag.putDouble("bossZ", bossZ);
		tag.putDouble("anchorX", anchorX);
		tag.putDouble("anchorY", anchorY);
		tag.putDouble("anchorZ", anchorZ);
		tag.putInt("seconds", seconds);
		CompoundTag r = new CompoundTag();
		// only the last few fights matter (a portal that old has long closed)
		results.forEach((k, v) -> {
			if (k > fightId - 32) {
				r.putByte(Integer.toString(k), v);
			}
		});
		tag.put("results", r);
		ListTag rings = new ListTag();
		for (BlockPos p : exitRings) {
			CompoundTag c = new CompoundTag();
			c.putInt("x", p.getX());
			c.putInt("y", p.getY());
			c.putInt("z", p.getZ());
			rings.add(c);
		}
		tag.put("exitRings", rings);
		return tag;
	}

	@SuppressWarnings("unused")
	private static final Class<?> KEEP = NbtUtils.class;
}
