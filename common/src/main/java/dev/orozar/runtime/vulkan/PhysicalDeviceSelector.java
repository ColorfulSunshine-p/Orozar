package dev.orozar.runtime.vulkan;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.VK;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceDriverProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceIDProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties2;
import org.lwjgl.vulkan.VkQueueFamilyProperties;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Enumerates physical devices and implements three-step selection: explicit
 * override, 16-byte deviceUUID match against Mojang's active renderer, then
 * DISCRETE &gt; VIRTUAL &gt; INTEGRATED scoring. The UUID is read via an FFM
 * downcall because LWJGL 3.4 no longer exposes the VK11 helper as a static
 * method.
 */
public final class PhysicalDeviceSelector {

    public record Candidate(
            VkPhysicalDevice device,
            byte[] deviceUuid,
            String name,
            int vendorId,
            int deviceId,
            int driverVersion,
            int driverId,
            int deviceType,
            int computeQueueFamily,
            AdapterClass adapterClass) {

        public Candidate {
            deviceUuid = deviceUuid.clone();
        }

        public byte[] deviceUuid() {
            return deviceUuid.clone();
        }

        public boolean uuidMatches(byte[] target) {
            return target != null && Arrays.equals(deviceUuid, target);
        }
    }

    /** Lightweight holder so callers need not import VkInstance. */
    public record VkInstanceHandle(org.lwjgl.vulkan.VkInstance instance) {
    }

    private static final MethodHandle GET_ID_PROPERTIES = resolveUuidFunction();

    private PhysicalDeviceSelector() {
    }

    private static MethodHandle resolveUuidFunction() {
        try {
            long address = VK.getFunctionProvider().getFunctionAddress("vkGetPhysicalDeviceIDProperties");
            if (address == 0L) {
                return null;
            }
            return Linker.nativeLinker().downcallHandle(MemorySegment.ofAddress(address),
                    FunctionDescriptor.ofVoid(ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG));
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static List<Candidate> enumerate(VkInstanceHandle handle) {
        IntBuffer count = MemoryUtil.memAllocInt(1);
        PointerBuffer devices = null;
        try {
            VK12.vkEnumeratePhysicalDevices(handle.instance(), count, null);
            int deviceCount = count.get(0);
            if (deviceCount == 0) {
                return List.of();
            }
            devices = MemoryUtil.memAllocPointer(deviceCount);
            VK12.vkEnumeratePhysicalDevices(handle.instance(), count, devices);

            List<Candidate> result = new ArrayList<>();
            for (int i = 0; i < deviceCount; i++) {
                VkPhysicalDevice device = new VkPhysicalDevice(devices.get(i), handle.instance());
                Candidate candidate = describe(device);
                if (candidate != null) {
                    result.add(candidate);
                }
            }
            return result;
        } finally {
            if (devices != null) {
                MemoryUtil.memFree(devices);
            }
            MemoryUtil.memFree(count);
        }
    }

    private static Candidate describe(VkPhysicalDevice device) {
        int queueFamily = findComputeQueue(device);
        if (queueFamily < 0) {
            return null;
        }
        VkPhysicalDeviceProperties properties = VkPhysicalDeviceProperties.calloc();
        VkPhysicalDeviceProperties2 properties2 = VkPhysicalDeviceProperties2.calloc();
        VkPhysicalDeviceDriverProperties driver = VkPhysicalDeviceDriverProperties.calloc();
        try {
            driver.sType$Default();
            properties2.pNext(driver.address());
            VK12.vkGetPhysicalDeviceProperties(device, properties);
            VK12.vkGetPhysicalDeviceProperties2(device, properties2);
            String name = MemoryUtil.memUTF8(properties.deviceName());
            AdapterClass adapter = AdapterClass.classify(
                    properties.deviceType(), properties.vendorID(), driver.driverID());
            return new Candidate(device, deviceUuid(device), name, properties.vendorID(),
                    properties.deviceID(), properties.driverVersion(), driver.driverID(),
                    properties.deviceType(), queueFamily, adapter);
        } finally {
            properties.free();
            properties2.free();
            driver.free();
        }
    }

    public static Candidate select(List<Candidate> candidates, byte[] targetUuid, String selector) {
        if (candidates.isEmpty()) {
            return null;
        }
        if (selector != null && !selector.isBlank() && !selector.equals("auto")) {
            for (Candidate candidate : candidates) {
                if (selector.equals(candidate.name())
                        || selector.equals(Integer.toString(candidate.deviceId()))
                        || selector.equals(Integer.toString(candidate.vendorId()))) {
                    return candidate;
                }
            }
        }
        if (targetUuid != null) {
            for (Candidate candidate : candidates) {
                if (candidate.uuidMatches(targetUuid)) {
                    return candidate;
                }
            }
        }
        return candidates.stream().max(Comparator.comparingInt(PhysicalDeviceSelector::score)).orElseThrow();
    }

    private static int score(Candidate candidate) {
        return switch (candidate.adapterClass()) {
            case DGPU -> 300;
            case VGPU -> 200;
            case MAC_IGPU -> 190;
            case AMD_IGPU -> 150;
            case INTEL_IGPU -> 100;
            default -> 0;
        };
    }

    private static int findComputeQueue(VkPhysicalDevice device) {
        IntBuffer count = MemoryUtil.memAllocInt(1);
        VkQueueFamilyProperties.Buffer families = null;
        try {
            VK12.vkGetPhysicalDeviceQueueFamilyProperties(device, count, null);
            int familyCount = count.get(0);
            if (familyCount == 0) {
                return -1;
            }
            families = VkQueueFamilyProperties.calloc(familyCount);
            VK12.vkGetPhysicalDeviceQueueFamilyProperties(device, count, families);
            for (int i = 0; i < families.capacity(); i++) {
                if ((families.get(i).queueFlags() & VK12.VK_QUEUE_COMPUTE_BIT) != 0) {
                    return i;
                }
            }
            return -1;
        } finally {
            if (families != null) {
                MemoryUtil.memFree(families);
            }
            MemoryUtil.memFree(count);
        }
    }

    private static byte[] deviceUuid(VkPhysicalDevice device) {
        byte[] uuid = new byte[16];
        if (GET_ID_PROPERTIES == null) {
            return uuid;
        }
        VkPhysicalDeviceIDProperties properties = VkPhysicalDeviceIDProperties.calloc();
        try {
            GET_ID_PROPERTIES.invokeExact(device.address(), properties.address());
            ByteBuffer buffer = properties.deviceUUID();
            buffer.get(uuid);
            buffer.rewind();
            return uuid;
        } catch (Throwable ignored) {
            return new byte[16];
        } finally {
            properties.free();
        }
    }
}
