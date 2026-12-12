package dev.orozar.runtime.vulkan;

/** Warp-0 coalesced workgroup and odd-stride SRAM geometry (spec section 5). */
public final class WorkgroupGeometry {

    public static final int LOCAL_X = 5;
    public static final int LOCAL_Y = 5;
    public static final int LOCAL_Z = 16;
    public static final int WARP0_COLUMNS = LOCAL_X * LOCAL_Y; // 25 contiguous lanes
    public static final int WARP_SIZE = 32;
    public static final int LOCAL_INVOCATIONS = WARP0_COLUMNS * LOCAL_Z; // 400

    public static final int MAX_SRAM_BYTES = 16 * 1024;
    public static final int MAX_ODD_SLOTS = 161;

    private WorkgroupGeometry() {
    }

    /** Rounds to the next odd stride, coprime with 32 bank indices. */
    public static int oddStride(int hoistedValues) {
        int stride = Math.max(1, hoistedValues) | 1;
        return Math.min(stride, MAX_ODD_SLOTS);
    }

    public static int sramBytes(int columns, int stride) {
        return columns * stride * Float.BYTES;
    }

    public static boolean fitsSram(int columns, int stride) {
        return sramBytes(columns, stride) <= MAX_SRAM_BYTES;
    }

    public static int dispatchGroups(int workItems, int localSize) {
        return (workItems + localSize - 1) / localSize;
    }

    /** True when thread indices 0..24 are guaranteed to be Warp 0. */
    public static boolean warp0Coalesced() {
        return WARP0_COLUMNS < WARP_SIZE && LOCAL_Z > 1;
    }

    public static String describe(int hoistedValues) {
        int stride = oddStride(hoistedValues);
        return LOCAL_X + "x" + LOCAL_Y + "x" + LOCAL_Z
                + " (warp0=" + WARP0_COLUMNS + ", stride=" + stride
                + ", sram=" + sramBytes(WARP0_COLUMNS, stride) + "B)";
    }
}
