package moonahmc.metacelestial.client;

import com.mojang.blaze3d.platform.NativeImage;
import moonahmc.metacelestial.Metacelestial;
import moonahmc.metacelestial.Palette;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Pictures made when the game loads its resources, out of Minecraft's own: nothing of Mojang's is shipped in this mod,
 * and a resource pack that repaints the Wither or the particles repaints these too.
 * <ul>
 * <li><b>The white remix.</b> The boss is the Wither's model in the Wither's skin, turned white: every pixel keeps its
 * place in the order from darkest to lightest, and that order is laid over our own ramp (deep violet shadow to bone
 * white, a breath of gold at the top). What the Wither's skin has as its few brightest pixels (its eyes and mouths)
 * becomes the wound magenta, and a second picture of only those, to glow. The Dying Stars (the wither skeleton), the
 * cherubs' wings (the elytra) and the stars' swords (the stone sword) get the same ramp.</li>
 * <li><b>Cracks.</b> Five pictures in the Wither's layout, each with more cracks than the last, for the boss as its
 * health goes.</li>
 * <li><b>The sea floor.</b> Sheets stamped full of the game's sparkle particles and of words in the enchanting table's
 * alphabet, in the sea's colours, and two hazes made from the enchantment glint and the End portal's stars.</li>
 * </ul>
 */
final class Remix {
	private static final ResourceLocation VANILLA_WITHER = ResourceLocation.withDefaultNamespace("textures/entity/wither/wither.png");
	private static final ResourceLocation VANILLA_SKELETON = ResourceLocation.withDefaultNamespace("textures/entity/skeleton/wither_skeleton.png");
	private static final ResourceLocation VANILLA_ELYTRA = ResourceLocation.withDefaultNamespace("textures/entity/elytra.png");
	private static final ResourceLocation VANILLA_SWORD = ResourceLocation.withDefaultNamespace("textures/item/stone_sword.png");
	private static final ResourceLocation WITHER = Metacelestial.id("remix/wither"), EYES = Metacelestial.id("remix/wither_eyes");
	private static final ResourceLocation STAR = Metacelestial.id("remix/dying_star"), WINGS = Metacelestial.id("remix/wings");
	private static final ResourceLocation BLADE = Metacelestial.id("remix/blade");
	private static final ResourceLocation[] CRACKS = new ResourceLocation[6];
	static final ResourceLocation SEA_SPARKS = Metacelestial.id("remix/sea_sparks"), SEA_GLYPHS = Metacelestial.id("remix/sea_glyphs");
	static final ResourceLocation SEA_HAZE = Metacelestial.id("remix/sea_haze"), SEA_DEEP = Metacelestial.id("remix/sea_deep");
	private static final int SHEET = 512;
	/** The ramp's ends: the deepest shadow, the general shade, and bone. */
	private static final int DEEP = 0x6B5A7C, SHADE = 0xC9BFD2;
	/** The sea's lights. */
	private static final int[] SEA = {Palette.BONE, Palette.BLUSH, Palette.WOUND, Palette.MINT, Palette.GOLD, Palette.AQUA, Palette.AZURE, Palette.VIOLET,
			Palette.TEAL, Palette.AQUA, Palette.VIOLET, Palette.AZURE};
	private static boolean wither, eyes, star, wings, blade, cracks;

	static {
		for (int i = 1; i < CRACKS.length; i++) {
			CRACKS[i] = Metacelestial.id("remix/wither_cracks_" + i);
		}
	}

	private Remix() {
	}

	// ------------------------------------------------------------------ what the renderers ask for

	static ResourceLocation wither() {
		return wither ? WITHER : VANILLA_WITHER;
	}

	/** Only the eyes and mouths, to glow; null if the skin had none we could find. */
	static ResourceLocation witherEyes() {
		return eyes ? EYES : null;
	}

	/** How cracked it is at this health: 0 (whole) to 5. */
	static int crackStage(float hp) {
		return hp < 0.20f ? 5 : hp < 0.35f ? 4 : hp < 0.50f ? 3 : hp < 0.65f ? 2 : hp < 0.85f ? 1 : 0;
	}

	static ResourceLocation cracks(int stage) {
		return cracks && stage > 0 && stage < CRACKS.length ? CRACKS[stage] : null;
	}

	static ResourceLocation star() {
		return star ? STAR : VANILLA_SKELETON;
	}

	static ResourceLocation wings() {
		return wings ? WINGS : VANILLA_ELYTRA;
	}

	static ResourceLocation blade() {
		return blade ? BLADE : VANILLA_SWORD;
	}

	// ------------------------------------------------------------------ making them

	/** The game has (re)loaded its resources. On the render thread. */
	static void reload(ResourceManager manager) {
		wither = eyes = star = wings = blade = cracks = false;
		try {
			NativeImage skin = read(manager, VANILLA_WITHER);
			if (skin != null) {
				NativeImage glow = new NativeImage(skin.getWidth(), skin.getHeight(), true);
				NativeImage white = whiten(skin, glow);
				eyes = !blank(glow);
				for (int stage = 1; stage < CRACKS.length; stage++) {
					register(CRACKS[stage], cracked(white, stage));
				}
				cracks = true;
				register(WITHER, white);
				register(EYES, glow);
				wither = true;
				skin.close();
			}
			star = remix(manager, VANILLA_SKELETON, STAR);
			wings = remix(manager, VANILLA_ELYTRA, WINGS);
			blade = remix(manager, VANILLA_SWORD, BLADE);
		} catch (Exception e) {
			Metacelestial.LOG.error("Could not make the white skins from the game's own; the plain ones are used", e);
		}
		try {
			sea(manager);
		} catch (Exception e) {
			Metacelestial.LOG.error("Could not make the sea floor's pictures", e);
		}
	}

	private static boolean remix(ResourceManager manager, ResourceLocation from, ResourceLocation to) throws Exception {
		NativeImage image = read(manager, from);
		if (image == null) {
			return false;
		}
		register(to, whiten(image, null));
		image.close();
		return true;
	}

	private static NativeImage read(ResourceManager manager, ResourceLocation location) throws Exception {
		Optional<Resource> resource = manager.getResource(location);
		if (resource.isEmpty()) {
			return null;
		}
		try (InputStream in = resource.get().open()) {
			return NativeImage.read(in);
		}
	}

	private static void register(ResourceLocation location, NativeImage image) {
		Minecraft.getInstance().getTextureManager().register(location, new DynamicTexture(image));
	}

	// a NativeImage's pixels are alpha, blue, green, red from the top byte down
	private static int a(int abgr) {
		return abgr >>> 24;
	}

	private static int rgb(int abgr) {
		return (abgr & 0xFF) << 16 | (abgr & 0xFF00) | (abgr >> 16 & 0xFF);
	}

	private static int abgr(int rgb, int alpha) {
		return alpha << 24 | (rgb & 0xFF) << 16 | (rgb & 0xFF00) | (rgb >> 16 & 0xFF);
	}

	private static float light(int abgr) {
		return (0.299f * (abgr & 0xFF) + 0.587f * (abgr >> 8 & 0xFF) + 0.114f * (abgr >> 16 & 0xFF)) / 255f;
	}

	private static boolean blank(NativeImage image) {
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				if (a(image.getPixelRGBA(x, y)) != 0) {
					return false;
				}
			}
		}
		return true;
	}

	/**
	 * A skin's white twin. Each pixel's brightness is ranked among all the skin's visible pixels (0 the darkest, 1 the
	 * lightest), and the rank picks the colour, so it doesn't matter how dark the skin was to begin with. If `glow` is
	 * given and the skin has a few pixels far brighter than the rest (a Wither's eyes), those turn magenta and are
	 * copied onto it.
	 */
	private static NativeImage whiten(NativeImage skin, NativeImage glow) {
		int w = skin.getWidth(), h = skin.getHeight();
		float[] seen = new float[w * h];
		int n = 0;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int p = skin.getPixelRGBA(x, y);
				if (a(p) > 10) {
					seen[n++] = light(p);
				}
			}
		}
		NativeImage out = new NativeImage(w, h, true);
		if (n == 0) {
			return out;
		}
		float[] sorted = Arrays.copyOf(seen, n);
		Arrays.sort(sorted);
		float middle = sorted[n / 2], top = sorted[n - 1];
		boolean features = glow != null && top - middle > 0.25f;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int p = skin.getPixelRGBA(x, y);
				if (a(p) <= 10) {
					continue;
				}
				float l = light(p);
				if (features && l > middle + (top - middle) * 0.5f) {
					out.setPixelRGBA(x, y, abgr(Palette.WOUND, a(p)));
					glow.setPixelRGBA(x, y, abgr(Palette.WOUND, 255));
					continue;
				}
				float rank = (lower(sorted, l) + upper(sorted, l)) / 2f / n;
				int c = rank < 0.12f ? Palette.mix(DEEP, SHADE, rank / 0.12f) : Palette.mix(SHADE, Palette.BONE, (float) Math.pow((rank - 0.12f) / 0.88f, 0.8));
				c = Palette.mix(c, Palette.GOLD, Math.max(0f, Math.min(0.3f, (rank - 0.9f) * 3f)));
				out.setPixelRGBA(x, y, abgr(c, a(p)));
			}
		}
		return out;
	}

	private static int lower(float[] sorted, float v) {
		int lo = 0, hi = sorted.length;
		while (lo < hi) {
			int mid = (lo + hi) >>> 1;
			if (sorted[mid] < v) {
				lo = mid + 1;
			} else {
				hi = mid;
			}
		}
		return lo;
	}

	private static int upper(float[] sorted, float v) {
		int lo = 0, hi = sorted.length;
		while (lo < hi) {
			int mid = (lo + hi) >>> 1;
			if (sorted[mid] <= v) {
				lo = mid + 1;
			} else {
				hi = mid;
			}
		}
		return lo;
	}

	/**
	 * Cracks over a skin: thin magenta lines with a dark edge, wandering over whatever is painted there and stopping
	 * where the skin does. Stage 2 has all of stage 1's cracks and more, and so on: they only ever grow.
	 */
	private static NativeImage cracked(NativeImage skin, int stage) {
		int w = skin.getWidth(), h = skin.getHeight();
		NativeImage out = new NativeImage(w, h, true);
		Random random = new Random(0xC4AC4EDL);
		int lines = stage * 9 * Math.max(1, w / 64);
		int edge = abgr(Palette.BLOOD_DUSK, 150), core = abgr(Palette.WOUND, 255), hot = abgr(Palette.mix(Palette.WOUND, Palette.BONE, 0.45f), 255);
		for (int i = 0; i < lines; i++) {
			double x = random.nextInt(w), y = random.nextInt(h);
			double a = random.nextDouble() * Math.PI * 2;
			int length = (4 + random.nextInt(9)) * Math.max(1, w / 64);
			boolean bright = random.nextInt(3) == 0;
			if (a(skin.getPixelRGBA((int) x, (int) y)) <= 10) {
				continue; // (the dice are still thrown, so the later cracks stay where they were)
			}
			for (int step = 0; step < length; step++) {
				int px = (int) Math.floor(x), py = (int) Math.floor(y);
				if (px < 0 || py < 0 || px >= w || py >= h || a(skin.getPixelRGBA(px, py)) <= 10) {
					break;
				}
				out.setPixelRGBA(px, py, bright ? hot : core);
				// a shadow beside it, where there's skin and no crack yet
				int sx = px + (Math.abs(Math.cos(a)) > 0.7 ? 0 : 1), sy = py + (Math.abs(Math.cos(a)) > 0.7 ? 1 : 0);
				if (sx < w && sy < h && a(skin.getPixelRGBA(sx, sy)) > 10 && a(out.getPixelRGBA(sx, sy)) == 0) {
					out.setPixelRGBA(sx, sy, edge);
				}
				a += (random.nextDouble() - 0.5) * 1.1;
				x += Math.cos(a);
				y += Math.sin(a);
			}
		}
		return out;
	}

	// ------------------------------------------------------------------ the sea floor

	/** A sprite as light: how bright each pixel is (its colour's brightness times how solid it is), 0..1. */
	private record Stamp(int w, int h, float[] light) {
	}

	private static Stamp stamp(ResourceManager manager, String path) {
		try {
			NativeImage image = read(manager, ResourceLocation.withDefaultNamespace(path));
			if (image == null) {
				return null;
			}
			// an animated picture is a strip of frames: the top one will do
			int w = image.getWidth(), h = Math.min(image.getHeight(), w);
			float[] light = new float[w * h];
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int p = image.getPixelRGBA(x, y);
					light[y * w + x] = Math.max(0.35f, light(p)) * a(p) / 255f;
				}
			}
			image.close();
			return new Stamp(w, h, light);
		} catch (Exception e) {
			return null;
		}
	}

	private static List<Stamp> stamps(ResourceManager manager, String... paths) {
		List<Stamp> out = new ArrayList<>();
		for (String path : paths) {
			Stamp s = stamp(manager, path);
			if (s != null) {
				out.add(s);
			}
		}
		return out;
	}

	/** Light adds up: put this sprite on the sheet (which wraps at its edges), `scale` sheet pixels to one of its own. */
	private static void put(float[] sheet, Stamp s, int x0, int y0, int scale, boolean turned, int rgb, float bright) {
		float r = Palette.r(rgb) * bright, g = Palette.g(rgb) * bright, b = Palette.b(rgb) * bright;
		for (int y = 0; y < s.h * scale; y++) {
			for (int x = 0; x < s.w * scale; x++) {
				float l = s.light[(y / scale) * s.w + x / scale];
				if (l <= 0) {
					continue;
				}
				int px = Math.floorMod(x0 + (turned ? y : x), SHEET), py = Math.floorMod(y0 + (turned ? s.w * scale - 1 - x : y), SHEET);
				int o = (py * SHEET + px) * 3;
				sheet[o] = Math.min(1f, sheet[o] + r * l);
				sheet[o + 1] = Math.min(1f, sheet[o + 1] + g * l);
				sheet[o + 2] = Math.min(1f, sheet[o + 2] + b * l);
			}
		}
	}

	/** A sheet of light as a picture: black where there's none, and solid everywhere (it's added to what's behind it). */
	private static void registerLight(ResourceLocation location, float[] sheet, int size) {
		NativeImage image = new NativeImage(size, size, false);
		for (int y = 0; y < size; y++) {
			for (int x = 0; x < size; x++) {
				int o = (y * size + x) * 3;
				int rgb = Math.round(sheet[o] * 255) << 16 | Math.round(sheet[o + 1] * 255) << 8 | Math.round(sheet[o + 2] * 255);
				image.setPixelRGBA(x, y, abgr(rgb, 255));
			}
		}
		register(location, image);
	}

	private static void sea(ResourceManager manager) {
		Random random = new Random(0x5EAF100DL);
		String[] names = new String[8 * 3 + 4];
		int k = 0;
		for (int i = 0; i < 8; i++) {
			names[k++] = "textures/particle/glitter_" + i + ".png";
			names[k++] = "textures/particle/spark_" + i + ".png";
			names[k++] = "textures/particle/generic_" + i + ".png";
		}
		names[k++] = "textures/particle/critical_hit.png";
		names[k++] = "textures/particle/enchanted_hit.png";
		names[k++] = "textures/particle/nautilus.png";
		names[k] = "textures/particle/glint.png";
		List<Stamp> sparkles = stamps(manager, names);
		String[] letters = new String[26];
		for (int i = 0; i < 26; i++) {
			letters[i] = "textures/particle/sga_" + (char) ('a' + i) + ".png";
		}
		List<Stamp> glyphs = stamps(manager, letters);
		List<Stamp> soft = stamps(manager, "textures/particle/glow.png", "textures/particle/flash.png");

		// sparkles: many small, a few big; here and there a soft glow under a cluster
		float[] sparks = new float[SHEET * SHEET * 3];
		if (!sparkles.isEmpty()) {
			for (int i = 0; i < 420; i++) {
				int scale = i < 300 ? 1 : i < 390 ? 2 : 3;
				put(sparks, sparkles.get(random.nextInt(sparkles.size())), random.nextInt(SHEET), random.nextInt(SHEET), scale, random.nextBoolean(),
						SEA[random.nextInt(SEA.length)], 0.45f + 0.55f * random.nextFloat());
			}
		}
		for (int i = 0; i < 14 && !soft.isEmpty(); i++) {
			put(sparks, soft.get(random.nextInt(soft.size())), random.nextInt(SHEET), random.nextInt(SHEET), 2 + random.nextInt(2), false,
					SEA[random.nextInt(SEA.length)], 0.22f);
		}
		registerLight(SEA_SPARKS, sparks, SHEET);

		// words in the enchanting table's alphabet, written across and down, with a sparkle here and there between them
		float[] words = new float[SHEET * SHEET * 3];
		if (!glyphs.isEmpty()) {
			for (int i = 0; i < 64; i++) {
				int scale = i < 44 ? 1 : i < 58 ? 2 : 3;
				boolean down = random.nextInt(3) == 0;
				int x = random.nextInt(SHEET), y = random.nextInt(SHEET), rgb = SEA[random.nextInt(SEA.length)];
				float bright = 0.4f + 0.6f * random.nextFloat();
				for (int letter = 0, count = 3 + random.nextInt(7); letter < count; letter++) {
					Stamp s = glyphs.get(random.nextInt(glyphs.size()));
					put(words, s, x, y, scale, false, rgb, bright);
					if (down) {
						y += (s.h + 1) * scale;
					} else {
						x += (s.w - 1) * scale;
					}
				}
			}
		}
		for (int i = 0; i < 90 && !sparkles.isEmpty(); i++) {
			put(words, sparkles.get(random.nextInt(sparkles.size())), random.nextInt(SHEET), random.nextInt(SHEET), 1, false, SEA[random.nextInt(SEA.length)],
					0.3f + 0.4f * random.nextFloat());
		}
		registerLight(SEA_GLYPHS, words, SHEET);

		// the haze: the enchantment glint, its streaks coloured by where on the sheet they are
		int size = 256;
		float[] haze = new float[size * size * 3];
		try {
			NativeImage glint = read(manager, ResourceLocation.withDefaultNamespace("textures/misc/enchanted_glint_item.png"));
			if (glint != null) {
				int gw = glint.getWidth(), gh = glint.getHeight();
				int[] ramp = {Palette.ROYAL_ROT, Palette.VIOLET, Palette.AZURE, Palette.TEAL, Palette.WOUND, Palette.ROYAL_ROT};
				for (int y = 0; y < size; y++) {
					for (int x = 0; x < size; x++) {
						// between the glint's pixels, so it comes out soft
						double fx = (x + 0.5) * gw / size - 0.5, fy = (y + 0.5) * gh / size - 0.5;
						int x0 = (int) Math.floor(fx), y0 = (int) Math.floor(fy);
						double tx = fx - x0, ty = fy - y0;
						double l = light(glint.getPixelRGBA(Math.floorMod(x0, gw), Math.floorMod(y0, gh))) * (1 - tx) * (1 - ty)
								+ light(glint.getPixelRGBA(Math.floorMod(x0 + 1, gw), Math.floorMod(y0, gh))) * tx * (1 - ty)
								+ light(glint.getPixelRGBA(Math.floorMod(x0, gw), Math.floorMod(y0 + 1, gh))) * (1 - tx) * ty
								+ light(glint.getPixelRGBA(Math.floorMod(x0 + 1, gw), Math.floorMod(y0 + 1, gh))) * tx * ty;
						l = Math.pow(Math.min(1, l * 1.9), 1.4);
						// a colour that wanders across the sheet and comes back to where it began at the edges
						double hue = 0.5 + 0.5 * Math.sin(Math.PI * 2 * (x / (double) size + 0.35 * Math.sin(Math.PI * 2 * y / size)));
						double at = hue * (ramp.length - 1);
						int i = Math.min(ramp.length - 2, (int) at);
						int rgb = Palette.mix(ramp[i], ramp[i + 1], (float) (at - i));
						int o = (y * size + x) * 3;
						haze[o] = (float) (Palette.r(rgb) * l);
						haze[o + 1] = (float) (Palette.g(rgb) * l);
						haze[o + 2] = (float) (Palette.b(rgb) * l);
					}
				}
				glint.close();
			}
		} catch (Exception e) {
			Metacelestial.LOG.warn("No enchantment glint to make the sea's haze from: {}", e.toString());
		}
		registerLight(SEA_HAZE, haze, size);

		// the deepest layer: the End portal's own stars, cool-coloured
		float[] deep = new float[size * size * 3];
		try {
			NativeImage portal = read(manager, ResourceLocation.withDefaultNamespace("textures/entity/end_portal.png"));
			if (portal != null) {
				int pw = portal.getWidth(), ph = portal.getHeight();
				int[] ramp = {Palette.AQUA, Palette.BONE, Palette.VIOLET, Palette.TEAL, Palette.AZURE, Palette.AQUA};
				for (int y = 0; y < size; y++) {
					for (int x = 0; x < size; x++) {
						double l = Math.min(1, light(portal.getPixelRGBA(x * pw / size, y * ph / size)) * 1.8);
						double hue = 0.5 + 0.5 * Math.sin(Math.PI * 2 * (y / (double) size + 0.4 * Math.sin(Math.PI * 2 * x / size)));
						double at = hue * (ramp.length - 1);
						int i = Math.min(ramp.length - 2, (int) at);
						int rgb = Palette.mix(ramp[i], ramp[i + 1], (float) (at - i));
						int o = (y * size + x) * 3;
						deep[o] = (float) (Palette.r(rgb) * l);
						deep[o + 1] = (float) (Palette.g(rgb) * l);
						deep[o + 2] = (float) (Palette.b(rgb) * l);
					}
				}
				portal.close();
			}
		} catch (Exception e) {
			Metacelestial.LOG.warn("No End portal picture to make the sea's deep stars from: {}", e.toString());
		}
		registerLight(SEA_DEEP, deep, size);
	}
}
