package moonahmc.saprocelestial;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.Consumer;

/** Messages from the server to the client's drawing code. The server is the source of truth; nothing comes back. */
public final class Net {
	/** Set by the client entrypoint; null on a dedicated server (which never receives these). */
	public static Consumer<CustomPacketPayload> clientHandler;

	private Net() {
	}

	private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payload(String path) {
		return new CustomPacketPayload.Type<>(Saprocelestial.id(path));
	}

	// flags in FightState
	public static final int SHIELD = 1, STAGGER = 2, VEIL = 4, LAST_LIGHT = 8, GUARD_DOWN = 16, DYING = 32, BODY_IMMUNE = 64, ENTERING = 128,
			VEIL_DOWN = 256, LEASH = 512, WHEEL_SPIN = 1024, NOVA_MINI = 2048, HALO_OUT = 4096;
	// which mechanic the second bar shows
	public static final byte GATE_NONE = 0, GATE_ORRERY = 1, GATE_FACETS = 2, GATE_HALO = 3, GATE_VEIL = 4, GATE_LAST_LIGHT = 5;

	/**
	 * A few times a second, to everyone in the arena: what the boss bar, the sky and the big effects need, also when the
	 * boss itself is too far away to be sent to you.
	 */
	public record FightState(boolean active, int bossId, double x, double y, double z, byte phase, float hp, float floor, int flags, byte gate,
							 float gateProgress, float nova, float novaStagger, float novaRadius, float novaMeter, int players, byte wheel,
							 float wheelLeft, int orrery, float skyDim) implements CustomPacketPayload {
		public static final Type<FightState> ID = payload("fight_state");
		public static final FightState NONE = new FightState(false, 0, 0, 0, 0, (byte) 0, 0, 0, 0, (byte) 0, 0, 0, 0, 0, 0, 0, (byte) -1, 0, 0, 0);
		public static final StreamCodec<RegistryFriendlyByteBuf, FightState> CODEC = StreamCodec.ofMember((s, buf) -> {
			buf.writeBoolean(s.active);
			buf.writeVarInt(s.bossId);
			buf.writeDouble(s.x);
			buf.writeDouble(s.y);
			buf.writeDouble(s.z);
			buf.writeByte(s.phase);
			buf.writeFloat(s.hp);
			buf.writeFloat(s.floor);
			buf.writeVarInt(s.flags);
			buf.writeByte(s.gate);
			buf.writeFloat(s.gateProgress);
			buf.writeFloat(s.nova);
			buf.writeFloat(s.novaStagger);
			buf.writeFloat(s.novaRadius);
			buf.writeFloat(s.novaMeter);
			buf.writeVarInt(s.players);
			buf.writeByte(s.wheel);
			buf.writeFloat(s.wheelLeft);
			buf.writeVarInt(s.orrery);
			buf.writeFloat(s.skyDim);
		}, buf -> new FightState(buf.readBoolean(), buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readByte(),
				buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
				buf.readFloat(), buf.readVarInt(), buf.readByte(), buf.readFloat(), buf.readVarInt(), buf.readFloat()));

		public boolean has(int flag) {
			return (flags & flag) != 0;
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return ID;
		}
	}

	// telegraph shapes
	public static final byte CIRCLE = 0, RING = 1, LINE = 2, CLOSING_RING = 3, SCORCH = 4, VORTEX = 5;

	/**
	 * A warning drawn flat on the water: a circle that fills (a = radius), a ring (a = radius, b = width), a line from the
	 * point (a = length, b = width, yaw = direction), a ring that closes in (a = start radius, b = end radius), the pink
	 * scorch a Nova leaves, or a swirl. It shows for `ticks` and the hit lands when it ends.
	 */
	public record Telegraph(byte shape, double x, double y, double z, float a, float b, float yaw, int ticks, int color) implements CustomPacketPayload {
		public static final Type<Telegraph> ID = payload("telegraph");
		public static final StreamCodec<RegistryFriendlyByteBuf, Telegraph> CODEC = StreamCodec.ofMember((t, buf) -> {
			buf.writeByte(t.shape);
			buf.writeDouble(t.x);
			buf.writeDouble(t.y);
			buf.writeDouble(t.z);
			buf.writeFloat(t.a);
			buf.writeFloat(t.b);
			buf.writeFloat(t.yaw);
			buf.writeVarInt(t.ticks);
			buf.writeInt(t.color);
		}, buf -> new Telegraph(buf.readByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
				buf.readVarInt(), buf.readInt()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return ID;
		}
	}

	/** A beam of light between two points for a while (the entrance, twin beams, the anchor chain, a tether). */
	public record Beam(double x1, double y1, double z1, double x2, double y2, double z2, float width, int ticks, int color) implements CustomPacketPayload {
		public static final Type<Beam> ID = payload("beam");
		public static final StreamCodec<RegistryFriendlyByteBuf, Beam> CODEC = StreamCodec.ofMember((b, buf) -> {
			buf.writeDouble(b.x1);
			buf.writeDouble(b.y1);
			buf.writeDouble(b.z1);
			buf.writeDouble(b.x2);
			buf.writeDouble(b.y2);
			buf.writeDouble(b.z2);
			buf.writeFloat(b.width);
			buf.writeVarInt(b.ticks);
			buf.writeInt(b.color);
		}, buf -> new Beam(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(),
				buf.readVarInt(), buf.readInt()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return ID;
		}
	}

	// burst kinds
	public static final byte FLASH = 0, SHATTER = 1, IMPLODE = 2, NOVA = 3, RIPPLE = 4, PILLAR = 5, SKY_FLASH = 6;

	/** A one-off effect at a point: a white flash, shards flying out, an implosion, the Nova's blast wave (size = radius)... */
	public record Burst(byte kind, double x, double y, double z, float size, int color) implements CustomPacketPayload {
		public static final Type<Burst> ID = payload("burst");
		public static final StreamCodec<RegistryFriendlyByteBuf, Burst> CODEC = StreamCodec.ofMember((b, buf) -> {
			buf.writeByte(b.kind);
			buf.writeDouble(b.x);
			buf.writeDouble(b.y);
			buf.writeDouble(b.z);
			buf.writeFloat(b.size);
			buf.writeInt(b.color);
		}, buf -> new Burst(buf.readByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readInt()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return ID;
		}
	}

	/** /saprocelestial quality: the server tells your own client which render tier to use (0 low, 1 medium, 2 high). */
	public record Quality(byte tier) implements CustomPacketPayload {
		public static final Type<Quality> ID = payload("quality");
		public static final StreamCodec<RegistryFriendlyByteBuf, Quality> CODEC = StreamCodec.ofMember((q, buf) -> buf.writeByte(q.tier),
				buf -> new Quality(buf.readByte()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return ID;
		}
	}

	/**
	 * A shove for your own player, done on your client so it's smooth: x and z are added to your speed, and a y above 0
	 * becomes your upward speed if it's more than you have (a geyser, a water pillar).
	 */
	public record Push(float x, float y, float z) implements CustomPacketPayload {
		public static final Type<Push> ID = payload("push");
		public static final StreamCodec<RegistryFriendlyByteBuf, Push> CODEC = StreamCodec.ofMember((p, buf) -> {
			buf.writeFloat(p.x);
			buf.writeFloat(p.y);
			buf.writeFloat(p.z);
		}, buf -> new Push(buf.readFloat(), buf.readFloat(), buf.readFloat()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return ID;
		}
	}

	/** A line over the hotbar from the fight (a hint, a phase name). */
	public record Banner(String key, int color, int ticks) implements CustomPacketPayload {
		public static final Type<Banner> ID = payload("banner");
		public static final StreamCodec<RegistryFriendlyByteBuf, Banner> CODEC = StreamCodec.ofMember((b, buf) -> {
			buf.writeUtf(b.key);
			buf.writeInt(b.color);
			buf.writeVarInt(b.ticks);
		}, buf -> new Banner(buf.readUtf(), buf.readInt(), buf.readVarInt()));

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return ID;
		}
	}

	static void register(RegisterPayloadHandlersEvent event) {
		PayloadRegistrar r = event.registrar("1");
		r.playToClient(FightState.ID, FightState.CODEC, (p, c) -> c.enqueueWork(() -> handle(p)));
		r.playToClient(Telegraph.ID, Telegraph.CODEC, (p, c) -> c.enqueueWork(() -> handle(p)));
		r.playToClient(Beam.ID, Beam.CODEC, (p, c) -> c.enqueueWork(() -> handle(p)));
		r.playToClient(Burst.ID, Burst.CODEC, (p, c) -> c.enqueueWork(() -> handle(p)));
		r.playToClient(Quality.ID, Quality.CODEC, (p, c) -> c.enqueueWork(() -> handle(p)));
		r.playToClient(Push.ID, Push.CODEC, (p, c) -> c.enqueueWork(() -> handle(p)));
		r.playToClient(Banner.ID, Banner.CODEC, (p, c) -> c.enqueueWork(() -> handle(p)));
	}

	private static void handle(CustomPacketPayload payload) {
		if (clientHandler != null) {
			clientHandler.accept(payload);
		}
	}

	public static void to(ServerPlayer player, CustomPacketPayload payload) {
		if (!(player instanceof net.neoforged.neoforge.common.util.FakePlayer) && player.connection != null) {
			PacketDistributor.sendToPlayer(player, payload);
		}
	}

	/** To everyone in that world. */
	public static void toLevel(ServerLevel level, CustomPacketPayload payload) {
		for (ServerPlayer p : level.players()) {
			to(p, payload);
		}
	}

	/** To everyone in that world within `range` of the point. */
	public static void near(ServerLevel level, Vec3 at, double range, CustomPacketPayload payload) {
		double r2 = range * range;
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(at) <= r2) {
				to(p, payload);
			}
		}
	}

	// ---- shorthands the fight uses all the time (everyone in the world gets them: the arena is one fight)

	public static void telegraph(ServerLevel level, byte shape, Vec3 at, double a, double b, float yaw, int ticks, int color) {
		toLevel(level, new Telegraph(shape, at.x, at.y, at.z, (float) a, (float) b, yaw, ticks, color));
	}

	public static void beam(ServerLevel level, Vec3 from, Vec3 to, double width, int ticks, int color) {
		toLevel(level, new Beam(from.x, from.y, from.z, to.x, to.y, to.z, (float) width, ticks, color));
	}

	public static void burst(ServerLevel level, byte kind, Vec3 at, double size, int color) {
		toLevel(level, new Burst(kind, at.x, at.y, at.z, (float) size, color));
	}

	public static void banner(ServerLevel level, String key, int color, int ticks) {
		toLevel(level, new Banner(key, color, ticks));
	}
}
