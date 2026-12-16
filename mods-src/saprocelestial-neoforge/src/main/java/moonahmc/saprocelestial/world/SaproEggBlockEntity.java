package moonahmc.saprocelestial.world;

import moonahmc.saprocelestial.Content;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** The egg's rings. All it remembers is when it was turned, so the rings can grow out over the first second. */
public final class SaproEggBlockEntity extends BlockEntity {
	/** Game time the dragon egg became this (0 = placed by hand: the rings are just there). */
	public long turnedAt;

	public SaproEggBlockEntity(BlockPos pos, BlockState state) {
		super(Content.EGG_BE.get(), pos, state);
	}

	void turnedNow() {
		turnedAt = level == null ? 0 : level.getGameTime();
		setChanged();
		if (level != null) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.putLong("turnedAt", turnedAt);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		turnedAt = tag.getLong("turnedAt");
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveWithoutMetadata(registries);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	/** The rings reach outside the block, so it can't be culled by the block's own box. */
	public AABB renderBox() {
		return new AABB(worldPosition).inflate(1.5);
	}
}
