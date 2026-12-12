package dev.orozar.runtime.vulkan;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocatorCreateInfo;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkApplicationInfo;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo;
import org.lwjgl.vulkan.VkCommandBufferBeginInfo;
import org.lwjgl.vulkan.VkCommandPoolCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkDeviceCreateInfo;
import org.lwjgl.vulkan.VkDeviceQueueCreateInfo;
import org.lwjgl.vulkan.VkInstance;
import org.lwjgl.vulkan.VkInstanceCreateInfo;
import org.lwjgl.vulkan.VkPhysicalDevice;
import org.lwjgl.vulkan.VkQueue;
import org.lwjgl.vulkan.VkSubmitInfo;

import java.nio.LongBuffer;
import java.util.List;

/**
 * Isolated logical VkDevice with a private compute queue, never shared with
 * Mojang's render device (spec section 2.1). All objects are owned solely by
 * Orozar so device-lost recovery can destroy/recreate them independently.
 */
public final class VulkanComputeDevice implements AutoCloseable {

    public static final int VK_ERROR_DEVICE_LOST = -4;
    public static final int VK_SUCCESS = 0;

    private final VkInstance instance;
    private final VkPhysicalDevice physicalDevice;
    private final VkDevice device;
    private final VkQueue queue;
    private final long commandPool;
    private final long shaderModule;
    private final long descriptorSetLayout;
    private final long pipelineLayout;
    private final long pipeline;
    private final long inputBuffer;
    private final long outputBuffer;
    private final long inputAllocation;
    private final long outputAllocation;
    private final long vmaAllocator;
    private final GpuTimer timer;

    private final PhysicalDeviceSelector.Candidate selected;
    private final byte[] pipelineCacheUuid;
    private final int batchChunks;
    private final int hoistedStride;

    private volatile boolean lost;
    private volatile boolean closed;

    private VulkanComputeDevice(VkInstance instance, PhysicalDeviceSelector.Candidate selected,
                                VkDevice device, VkQueue queue, long commandPool,
                                long shaderModule, long descriptorSetLayout, long pipelineLayout,
                                long pipeline, long inputBuffer, long outputBuffer,
                                long inputAllocation, long outputAllocation, long vmaAllocator,
                                GpuTimer timer, byte[] pipelineCacheUuid, int batchChunks,
                                int hoistedStride) {
        this.instance = instance;
        this.selected = selected;
        this.physicalDevice = selected.device();
        this.device = device;
        this.queue = queue;
        this.commandPool = commandPool;
        this.shaderModule = shaderModule;
        this.descriptorSetLayout = descriptorSetLayout;
        this.pipelineLayout = pipelineLayout;
        this.pipeline = pipeline;
        this.inputBuffer = inputBuffer;
        this.outputBuffer = outputBuffer;
        this.inputAllocation = inputAllocation;
        this.outputAllocation = outputAllocation;
        this.vmaAllocator = vmaAllocator;
        this.timer = timer;
        this.pipelineCacheUuid = pipelineCacheUuid.clone();
        this.batchChunks = batchChunks;
        this.hoistedStride = hoistedStride;
    }

    public static VulkanComputeDevice tryCreate(byte[] targetUuid, String deviceSelector,
                                                int hoistedValues, int batchChunks, int maxVramMb) {
        MemoryStack stack = MemoryStack.stackPush();
        try {
            VkApplicationInfo application = VkApplicationInfo.calloc(stack);
            application.sType$Default();
            application.pApplicationName(stack.ASCII("Orozar"));
            application.applicationVersion(VK12.VK_MAKE_VERSION(0, 1, 0));
            application.pEngineName(stack.ASCII("OrozarCompute"));
            application.engineVersion(VK12.VK_MAKE_VERSION(0, 1, 0));
            application.apiVersion(VK12.VK_API_VERSION_1_2);

            VkInstanceCreateInfo createInfo = VkInstanceCreateInfo.calloc(stack);
            createInfo.sType$Default();
            createInfo.pApplicationInfo(application);
            PointerBuffer instancePointer = stack.mallocPointer(1);
            VulkanObjects.check(VK12.vkCreateInstance(createInfo, null, instancePointer), "vkCreateInstance");
            VkInstance instance = new VkInstance(instancePointer.get(0), createInfo);

            List<PhysicalDeviceSelector.Candidate> candidates =
                    PhysicalDeviceSelector.enumerate(new PhysicalDeviceSelector.VkInstanceHandle(instance));
            if (candidates.isEmpty()) {
                VK12.vkDestroyInstance(instance, null);
                throw new IllegalStateException("No Vulkan 1.2+ physical device available");
            }
            PhysicalDeviceSelector.Candidate selected =
                    PhysicalDeviceSelector.select(candidates, targetUuid, deviceSelector);
            if (selected == null) {
                VK12.vkDestroyInstance(instance, null);
                throw new IllegalStateException("No matching Vulkan physical device");
            }

            VkDeviceQueueCreateInfo.Buffer queueInfo = VkDeviceQueueCreateInfo.calloc(1, stack);
            VkDeviceQueueCreateInfo queue = queueInfo.get(0);
            queue.sType$Default();
            queue.queueFamilyIndex(selected.computeQueueFamily());
            queue.pQueuePriorities(stack.floats(1.0F));

            VkDeviceCreateInfo deviceInfo = VkDeviceCreateInfo.calloc(stack);
            deviceInfo.sType$Default();
            deviceInfo.pQueueCreateInfos(queueInfo);
            PointerBuffer devicePointer = stack.mallocPointer(1);
            VulkanObjects.check(VK12.vkCreateDevice(selected.device(), deviceInfo, null, devicePointer),
                    "vkCreateDevice");
            VkDevice logical = new VkDevice(devicePointer.get(0), selected.device(), deviceInfo);

            PointerBuffer queuePointer = stack.mallocPointer(1);
            VK12.vkGetDeviceQueue(logical, selected.computeQueueFamily(), 0, queuePointer);
            VkQueue computeQueue = new VkQueue(queuePointer.get(0), logical);

            LongBuffer poolPointer = stack.mallocLong(1);
            VkCommandPoolCreateInfo poolInfo = VkCommandPoolCreateInfo.calloc(stack);
            poolInfo.sType$Default();
            poolInfo.queueFamilyIndex(selected.computeQueueFamily());
            poolInfo.flags(VK12.VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT);
            VulkanObjects.check(VK12.vkCreateCommandPool(logical, poolInfo, null, poolPointer),
                    "vkCreateCommandPool");
            long pool = poolPointer.get(0);

            byte[] spirv = SpirvCompiler.compile(ShaderSources.DENSITY_COMPUTE);
            if (!SpirvCompiler.looksLikeSpirv(spirv)) {
                throw new IllegalStateException("glslang did not produce valid SPIR-V");
            }
            long shaderModule = VulkanObjects.shaderModule(logical, stack, spirv);
            long descriptorLayout = VulkanObjects.descriptorLayout(logical, stack);
            long pipelineLayout = VulkanObjects.pipelineLayout(logical, stack, descriptorLayout);
            long computePipeline = VulkanObjects.pipeline(logical, stack, shaderModule, pipelineLayout,
                    hoistedValues);

            VmaAllocatorCreateInfo allocatorInfo = VmaAllocatorCreateInfo.calloc(stack);
            allocatorInfo.physicalDevice(selected.device());
            allocatorInfo.device(logical);
            allocatorInfo.instance(instance);
            allocatorInfo.vulkanApiVersion(VK12.VK_API_VERSION_1_2);
            PointerBuffer allocatorPointer = stack.mallocPointer(1);
            VulkanObjects.check(Vma.vmaCreateAllocator(allocatorInfo, allocatorPointer),
                    "vmaCreateAllocator");
            long allocator = allocatorPointer.get(0);

            long ssboBytes = (long) batchChunks * 4096L;
            long[] input = VulkanObjects.ssbo(logical, allocator, stack, ssboBytes);
            long[] output = VulkanObjects.ssbo(logical, allocator, stack, ssboBytes);

            org.lwjgl.vulkan.VkPhysicalDeviceProperties properties =
                    org.lwjgl.vulkan.VkPhysicalDeviceProperties.calloc(stack);
            VK12.vkGetPhysicalDeviceProperties(selected.device(), properties);
            GpuTimer gpuTimer = new GpuTimer(logical, properties.limits().timestampPeriod());

            return new VulkanComputeDevice(instance, selected, logical, computeQueue, pool,
                    shaderModule, descriptorLayout, pipelineLayout, computePipeline,
                    input[0], output[0], input[1], output[1], allocator, gpuTimer,
                    new byte[16], batchChunks, WorkgroupGeometry.oddStride(hoistedValues));
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to create isolated VkDevice", e);
        } finally {
            stack.close();
        }
    }

    /** Records and submits one compute dispatch for {@code chunks} chunks. */
    public void dispatch(int chunks) {
        ensureHealthy();
        try {
            VulkanObjects.dispatch(device, queue, commandPool, pipeline, chunks);
        } catch (DeviceLostException e) {
            lost = true;
            throw e;
        }
    }

    public byte[] pipelineCacheUuid() {
        return pipelineCacheUuid.clone();
    }

    public PhysicalDeviceSelector.Candidate selected() {
        return selected;
    }

    public AdapterClass adapterClass() {
        return selected.adapterClass();
    }

    public int batchChunks() {
        return batchChunks;
    }

    public int hoistedStride() {
        return hoistedStride;
    }

    public boolean isHealthy() {
        return !closed && !lost;
    }

    private void ensureHealthy() {
        if (closed) {
            throw new IllegalStateException("Vulkan device already closed");
        }
        if (lost) {
            throw new DeviceLostException(VK_ERROR_DEVICE_LOST);
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            VK12.vkDeviceWaitIdle(device);
            Vma.vmaDestroyBuffer(vmaAllocator, inputBuffer, inputAllocation);
            Vma.vmaDestroyBuffer(vmaAllocator, outputBuffer, outputAllocation);
            Vma.vmaDestroyAllocator(vmaAllocator);
            VK12.vkDestroyPipeline(device, pipeline, null);
            VK12.vkDestroyPipelineLayout(device, pipelineLayout, null);
            VK12.vkDestroyDescriptorSetLayout(device, descriptorSetLayout, null);
            VK12.vkDestroyShaderModule(device, shaderModule, null);
            VK12.vkDestroyCommandPool(device, commandPool, null);
            VK12.vkDestroyDevice(device, null);
            VK12.vkDestroyInstance(instance, null);
        } catch (RuntimeException ignored) {
            // A lost device cannot be cleanly destroyed; recovery recreates everything.
        }
    }
}
