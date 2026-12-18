package moonahmc.metacelestial.world;

import moonahmc.metacelestial.Content;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.boss.Fields;
import moonahmc.metacelestial.boss.Fight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The Calcified Nucleoagglomerate's clock: how long its Inversion Field has been up, and when it crumbles. */
public final class NucleoBlockEntity extends BlockEntity {
	/** Ticks with nothing to invert before it starves (nucleoagglomerateStarveSeconds). */
	public int starveTicks() {
		return moonahmc.metacelestial.MetaConfig.ticks(Metacelestial.cfg(level).nucleoagglomerateStarveSeconds);
	}

	/** Ticks it has been placed (the client keeps its own count going between updates). */
	public int age;
	/** True once a phase 7 Veil has been there to invert: from then on it lasts its full time. */
	public boolean fed;

	public NucleoBlockEntity(BlockPos pos, BlockState state) {
		super(Content.NUCLEO_BE.get(), pos, state);
	}

	public double radius() {
		return Metacelestial.cfg(level).nucleoagglomerateRadius;
	}

	static void serverTick(Level level, BlockPos pos, BlockState state, NucleoBlockEntity be) {
		if (!(level instanceof ServerLevel sl)) {
			return;
		}
		be.age++;
		Vec3 center = Vec3.atCenterOf(pos);
		Fields.touch(sl, center, be.radius(), true);
		if (!be.fed && Fight.veilUp(sl)) {
			be.fed = true;
			be.sync();
		}
		int life = Metacelestial.config.nucleoagglomerateSeconds * 20;
		if (!be.fed && be.age >= be.starveTicks()) {
			// nothing to invert: a little regeneration for whoever is inside, and it's gone
			for (ServerPlayer p : sl.players()) {
				if (p.position().distanceTo(center) <= be.radius()) {
					p.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 0));
				}
			}
			be.crumble(sl, pos);
		} else if (be.age >= life) {
			be.crumble(sl, pos);
		} else if (be.age % 40 == 0) {
			be.sync();
		}
	}

	private void crumble(ServerLevel level, BlockPos pos) {
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), pos.getX() + 0.5, pos.getY() + 0.5,
				pos.getZ() + 0.5, 30, 0.2, 0.2, 0.2, 0.05);
		level.sendParticles(ParticleTypes.WHITE_ASH, pos.getX() + 0.5, pos.getY() + 0.6, pos.getZ() + 0.5, 40, 0.4, 0.4, 0.4, 0.02);
		level.playSound(null, pos, SoundEvents.BONE_BLOCK_BREAK, SoundSource.BLOCKS, 1.0f, 0.6f);
		level.playSound(null, pos, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.BLOCKS, 0.7f, 0.7f);
		// the sea closes over where it stood
		boolean sea = Arena.is(level) && pos.getY() == Arena.WATER_TOP;
		level.setBlock(pos, sea ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
	}

	private void sync() {
		setChanged();
		if (level != null) {
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.putInt("age", age);
		tag.putBoolean("fed", fed);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		age = tag.getInt("age");
		fed = tag.getBoolean("fed");
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		return saveWithoutMetadata(registries);
	}

	@Override
	public Packet<ClientGamePacketListener> getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	public AABB renderBox() {
		return new AABB(worldPosition).inflate(radius() + 1);
	}
}
