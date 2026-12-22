package dev.thekimcreates.curvify.placement;

/** Rail-local offsets in blocks: along the platform, up, away from the track. */
public record PlatformOffset(double x, int y, double z) {
    public static final PlatformOffset ZERO = new PlatformOffset(0, 0, 0);
    public static final int MAX_X = 512, MAX_Y = 384, MAX_Z = 64;
    public static final double MIN_Z = -1.875; // front lip must not cross the centreline

    public PlatformOffset {
        if (!Double.isFinite(x) || Math.abs(x) > MAX_X ||
                y < -MAX_Y || y > MAX_Y ||
                !Double.isFinite(z) || z < MIN_Z || z > MAX_Z) {
            throw new IllegalArgumentException("Invalid platform offsets");
        }
    }
}
