package dev.orozar.runtime.vulkan;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * Strict binary header validated before any cached VkPipelineCache is passed
 * to vkCreatePipelineCache (spec section 9.1), so a driver update invalidates
 * the cache instead of segfaulting the JVM.
 *
 * <p>Layout: MAGIC | modVersionHash | vendorID | deviceID | driverVersion |
 * pipelineCacheUUID[16] | CRC32 = 40 bytes. (The plan calls this "36 bytes";
 * its own field list sums to 40, so the implementation is self-consistent.)</p>
 */
public final class PipelineCacheGuard {

    public static final int MAGIC = 0x4F524F5A; // "OROZ"
    public static final int HEADER_BYTES = 40;
    public static final int UUID_BYTES = 16;
    public static final int VERSION = 1;

    private PipelineCacheGuard() {
    }

    public record Identity(int modVersionHash, int vendorId, int deviceId,
                           int driverVersion, byte[] cacheUuid) {
        public Identity {
            if (cacheUuid == null || cacheUuid.length != UUID_BYTES) {
                throw new IllegalArgumentException("pipelineCacheUUID must be 16 bytes");
            }
            cacheUuid = cacheUuid.clone();
        }

        @Override
        public byte[] cacheUuid() {
            return cacheUuid.clone();
        }

        public boolean cacheUuidIsValid() {
            return cacheUuid.length == UUID_BYTES;
        }
    }

    public static byte[] wrap(byte[] driverBlob, Identity identity) {
        byte[] result = new byte[HEADER_BYTES + driverBlob.length];
        ByteBuffer buffer = ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putInt(MAGIC);
        buffer.putInt(identity.modVersionHash());
        buffer.putInt(identity.vendorId());
        buffer.putInt(identity.deviceId());
        buffer.putInt(identity.driverVersion());
        buffer.put(identity.cacheUuid());
        CRC32 crc = new CRC32();
        crc.update(result, 0, HEADER_BYTES - Integer.BYTES);
        buffer.putInt((int) crc.getValue());
        System.arraycopy(driverBlob, 0, result, HEADER_BYTES, driverBlob.length);
        return result;
    }

    public static boolean isValid(byte[] file, Identity expected) {
        if (file == null || file.length < HEADER_BYTES) {
            return false;
        }
        ByteBuffer buffer = ByteBuffer.wrap(file, 0, HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        if (buffer.getInt() != MAGIC
                || buffer.getInt() != expected.modVersionHash()
                || buffer.getInt() != expected.vendorId()
                || buffer.getInt() != expected.deviceId()
                || buffer.getInt() != expected.driverVersion()) {
            return false;
        }
        byte[] uuid = new byte[UUID_BYTES];
        buffer.get(uuid);
        if (!Arrays.equals(uuid, expected.cacheUuid())) {
            return false;
        }
        CRC32 crc = new CRC32();
        crc.update(file, 0, HEADER_BYTES - Integer.BYTES);
        return buffer.getInt() == (int) crc.getValue();
    }

    public static byte[] driverBlob(byte[] file) {
        if (file == null || file.length <= HEADER_BYTES) {
            return new byte[0];
        }
        return Arrays.copyOfRange(file, HEADER_BYTES, file.length);
    }
}
