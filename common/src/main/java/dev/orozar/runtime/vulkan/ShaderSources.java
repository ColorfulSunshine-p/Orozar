package dev.orozar.runtime.vulkan;

/** Embedded GLSL 460 compute source (warp-0 coalesced, spec listing 5.1). */
public final class ShaderSources {

    private ShaderSources() {
    }

    public static final String DENSITY_COMPUTE = """
            #version 460
            // X/Y map to horizontal (X,Z) cell corners (5x5=25); Z maps to vertical slices (16).
            layout(local_size_x = 5, local_size_y = 5, local_size_z = 16) in;

            layout(constant_id = 0) const int  CELL_W       = 4;
            layout(constant_id = 1) const int  CELL_H       = 8;
            layout(constant_id = 2) const uint GRID_XZ      = 5u;
            layout(constant_id = 3) const uint GRID_Y       = 49u;
            layout(constant_id = 4) const int  MIN_Y        = -64;
            layout(constant_id = 5) const uint NUM_CHANNELS = 6u;

            const uint HOISTED_STRIDE = 41u; // emitted as (numHoisted | 1u), capped at 161
            shared float s_col2d[25 * 41];

            struct ChunkHeader { int blockX; int blockZ; uint flags; uint beardOffset; };
            layout(std430, set = 0, binding = 0) readonly buffer InBuf  { ChunkHeader chunks[]; };
            layout(std430, set = 0, binding = 1) writeonly buffer OutBuf { float outCorners[]; };

            void main() {
                uint lx = gl_LocalInvocationID.x;
                uint lz = gl_LocalInvocationID.y;
                uint ly = gl_LocalInvocationID.z;
                if (lx >= GRID_XZ || lz >= GRID_XZ) return;

                uint cIdx = gl_WorkGroupID.x;
                ChunkHeader ch = chunks[cIdx];
                uint col = lx * GRID_XZ + lz;
                uint sramBase = col * HOISTED_STRIDE;
                int wx = ch.blockX + int(lx) * CELL_W;
                int wz = ch.blockZ + int(lz) * CELL_W;

                // Stage 1: invocations 0..24 (Warp 0) evaluate 2D hoisted columns.
                if (ly == 0u) {
                    s_col2d[sramBase + 0u] = float(wx + wz);
                }
                barrier();

                uint channelStride = GRID_XZ * GRID_XZ * GRID_Y;
                uint chunkBase = cIdx * (NUM_CHANNELS * channelStride);
                for (uint yIdx = ly; yIdx < GRID_Y; yIdx += 16u) {
                    int wy = MIN_Y + int(yIdx) * CELL_H;
                    float value = s_col2d[sramBase] + float(wy) * 0.0;
                    uint cornerOffset = col * GRID_Y + yIdx;
                    for (uint c = 0u; c < NUM_CHANNELS; ++c) {
                        outCorners[chunkBase + c * channelStride + cornerOffset] = value;
                    }
                }
            }
            """;
}
