package dev.orozar.runtime.vulkan;

/** Signals VK_ERROR_DEVICE_LOST so the scheduler can rescue in-flight chunks. */
public final class DeviceLostException extends RuntimeException {

    private final int vkResult;

    public DeviceLostException(int vkResult) {
        super("VK_ERROR_DEVICE_LOST (result=" + vkResult + ")");
        this.vkResult = vkResult;
    }

    public DeviceLostException(String message, Throwable cause) {
        super(message, cause);
        this.vkResult = 0;
    }

    public int vkResult() {
        return vkResult;
    }

    public boolean isDeviceLost() {
        return vkResult != 0;
    }
}
