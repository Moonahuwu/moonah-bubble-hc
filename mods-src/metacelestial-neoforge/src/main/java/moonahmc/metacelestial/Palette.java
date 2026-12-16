package moonahmc.metacelestial;

/** The fight's colours (RGB). Magenta and pink hurt, mint helps, white and gold are the boss, purple and black are the world. */
public final class Palette {
	public static final int BONE = 0xFBF8EF;
	public static final int ROYAL_ROT = 0x7E2E84;
	public static final int WOUND = 0xD14081;
	public static final int BLUSH = 0xEF798A;
	public static final int VOID_INK = 0x110E04;
	public static final int MINT = 0xCCF5AC;
	public static final int GOLD = 0xF2D48A;
	public static final int BLOOD_DUSK = 0x3A0A1E;
	public static final int DEEP_ABYSS = 0x1E0B2B;
	// the sea's own lights: cooler ones, so the floor under the water isn't all one pink
	public static final int AQUA = 0x7FE3F0;
	public static final int AZURE = 0x5B8CFF;
	public static final int VIOLET = 0xA98BFF;
	public static final int TEAL = 0x3FD1B4;

	private Palette() {
	}

	public static float r(int rgb) {
		return ((rgb >> 16) & 0xFF) / 255f;
	}

	public static float g(int rgb) {
		return ((rgb >> 8) & 0xFF) / 255f;
	}

	public static float b(int rgb) {
		return (rgb & 0xFF) / 255f;
	}

	/** `a` blended towards `b` by `t` (0 = a, 1 = b). */
	public static int mix(int a, int b, float t) {
		t = Math.max(0, Math.min(1, t));
		int rr = Math.round(((a >> 16) & 0xFF) + (((b >> 16) & 0xFF) - ((a >> 16) & 0xFF)) * t);
		int gg = Math.round(((a >> 8) & 0xFF) + (((b >> 8) & 0xFF) - ((a >> 8) & 0xFF)) * t);
		int bb = Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
		return rr << 16 | gg << 8 | bb;
	}
}
