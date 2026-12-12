package dev.orozar.runtime.vulkan;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.vma.Vma;
import org.lwjgl.util.vma.VmaAllocationCreateInfo;
import org.lwjgl.vulkan.VK12;
import org.lwjgl.vulkan.VkBufferCreateInfo;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkCommandBufferAllocateInfo;
import org.lwjgl.vulkan.VkCommandBufferBeginInfo;
import org.lwjgl.vulkan.VkComputePipelineCreateInfo;
import org.lwjgl.vulkan.VkDescriptorSetLayoutBinding;
import org.lwjgl.vulkan.VkDescriptorSetLayoutCreateInfo;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPipelineLayoutCreateInfo;
import org.lwjgl.vulkan.VkPipelineShaderStageCreateInfo;
import org.lwjgl.vulkan.VkQueue;
import org.lwjgl.vulkan.VkShaderModuleCreateInfo;
import org.lwjgl.vulkan.VkSpecializationInfo;
import org.lwjgl.vulkan.VkSubmitInfo;

import java.nio.ByteBuffer;
import java.nio.LongBuffer;

/** Small Vulkan object factory helpers, kept separate to stay within javac limits. */
final class VulkanObjects {

    private VulkanObjects() {
    }

    static void check(int result, String operation) {
        if (result == VulkanConstants.VK_ERROR_DEVICE_LOST) {
            throw new DeviceLostException(result);
        }
        if (result != VulkanConstants.VK_SUCCESS) {
            throw new IllegalStateException(operation + " failed: " + result);
        }
    }

    static long shaderModule(VkDevice device, MemoryStack stack, byte[] spirv) {
        ByteBuffer code = stack.malloc(spirv.length);
        code.put(spirv).flip();
        VkShaderModuleCreateInfo info = VkShaderModuleCreateInfo.calloc(stack);
        info.sType$Default();
        info.pCode(code);
        LongBuffer module = stack.mallocLong(1);
        check(VK12.vkCreateShaderModule(device, info, null, module), "vkCreateShaderModule");
        return module.get(0);
    }

    static long descriptorLayout(VkDevice device, MemoryStack stack) {
        VkDescriptorSetLayoutBinding.Buffer bindings = VkDescriptorSetLayoutBinding.calloc(2, stack);
        VkDescriptorSetLayoutBinding in = bindings.get(0);
        in.binding(0);
        in.descriptorType(VK12.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER);
        in.descriptorCount(1);
        in.stageFlags(VK12.VK_SHADER_STAGE_COMPUTE_BIT);
        VkDescriptorSetLayoutBinding out = bindings.get(1);
        out.binding(1);
        out.descriptorType(VK12.VK_DESCRIPTOR_TYPE_STORAGE_BUFFER);
        out.descriptorCount(1);
        out.stageFlags(VK12.VK_SHADER_STAGE_COMPUTE_BIT);

        VkDescriptorSetLayoutCreateInfo info = VkDescriptorSetLayoutCreateInfo.calloc(stack);
        info.sType$Default();
        info.pBindings(bindings);
        LongBuffer layout = stack.mallocLong(1);
        check(VK12.vkCreateDescriptorSetLayout(device, info, null, layout), "vkCreateDescriptorSetLayout");
        return layout.get(0);
    }

    static long pipelineLayout(VkDevice device, MemoryStack stack, long descriptorLayout) {
        LongBuffer layouts = stack.mallocLong(1);
        layouts.put(0, descriptorLayout);
        VkPipelineLayoutCreateInfo info = VkPipelineLayoutCreateInfo.calloc(stack);
        info.sType$Default();
        info.pSetLayouts(layouts);
        LongBuffer layout = stack.mallocLong(1);
        check(VK12.vkCreatePipelineLayout(device, info, null, layout), "vkCreatePipelineLayout");
        return layout.get(0);
    }

    static long pipeline(VkDevice device, MemoryStack stack, long shaderModule,
                         long layout, int hoistedValues) {
        VkPipelineShaderStageCreateInfo stage = VkPipelineShaderStageCreateInfo.calloc(stack);
        stage.sType$Default();
        stage.stage(VK12.VK_SHADER_STAGE_COMPUTE_BIT);
        stage.module(shaderModule);
        stage.pName(stack.ASCII("main"));

        int[] values = {
                WorkgroupGeometry.LOCAL_X, WorkgroupGeometry.LOCAL_Y, WorkgroupGeometry.LOCAL_Z,
                49, -64, 6, WorkgroupGeometry.oddStride(hoistedValues)
        };
        ByteBuffer constants = stack.malloc(values.length * Integer.BYTES);
        for (int value : values) {
            constants.putInt(value);
        }
        constants.flip();

        org.lwjgl.vulkan.VkSpecializationMapEntry.Buffer entries =
                org.lwjgl.vulkan.VkSpecializationMapEntry.calloc(values.length, stack);
        for (int i = 0; i < values.length; i++) {
            org.lwjgl.vulkan.VkSpecializationMapEntry entry = entries.get(i);
            entry.constantID(i);
            entry.offset(i * Integer.BYTES);
            entry.size(Integer.BYTES);
        }
        VkSpecializationInfo spec = VkSpecializationInfo.calloc(stack);
        spec.pMapEntries(entries);
        spec.pData(constants);
        stage.pSpecializationInfo(spec);

        VkComputePipelineCreateInfo.Buffer pipelines = VkComputePipelineCreateInfo.calloc(1, stack);
        VkComputePipelineCreateInfo info = pipelines.get(0);
        info.sType$Default();
        info.stage(stage);
        info.layout(layout);
        LongBuffer result = stack.mallocLong(1);
        check(VK12.vkCreateComputePipelines(device, 0L, pipelines, null, result), "vkCreateComputePipelines");
        return result.get(0);
    }

    static void dispatch(VkDevice device, VkQueue queue, long commandPool, long pipeline,
                         int chunks, GpuTimer timer) {
        MemoryStack stack = MemoryStack.stackPush();
        try {
            PointerBuffer commandBuffer = stack.mallocPointer(1);
            VkCommandBufferAllocateInfo allocate = VkCommandBufferAllocateInfo.calloc(stack);
            allocate.sType$Default();
            allocate.commandPool(commandPool);
            allocate.level(VK12.VK_COMMAND_BUFFER_LEVEL_PRIMARY);
            allocate.commandBufferCount(1);
            check(VK12.vkAllocateCommandBuffers(device, allocate, commandBuffer), "vkAllocateCommandBuffers");
            long handle = commandBuffer.get(0);

            VkCommandBuffer command = new VkCommandBuffer(handle, device);
            VkCommandBufferBeginInfo begin = VkCommandBufferBeginInfo.calloc(stack);
            begin.sType$Default();
            check(VK12.vkBeginCommandBuffer(command, begin), "vkBeginCommandBuffer");

            if (timer != null) {
                timer.begin(command);
            }
            VK12.vkCmdBindPipeline(command, VK12.VK_PIPELINE_BIND_POINT_COMPUTE, pipeline);
            VK12.vkCmdDispatch(command, Math.max(1, chunks), 1, 1);
            if (timer != null) {
                timer.end(command);
            }
            check(VK12.vkEndCommandBuffer(command), "vkEndCommandBuffer");

            PointerBuffer commandBuffers = stack.mallocPointer(1);
            commandBuffers.put(0, handle);
            VkSubmitInfo submit = VkSubmitInfo.calloc(stack);
            submit.sType$Default();
            submit.pCommandBuffers(commandBuffers);
            check(VK12.vkQueueSubmit(queue, submit, 0L), "vkQueueSubmit");
            VK12.vkQueueWaitIdle(queue);
            if (timer != null) {
                timer.readMs();
            }

            PointerBuffer freeList = stack.mallocPointer(1);
            freeList.put(0, handle);
            VK12.vkFreeCommandBuffers(device, commandPool, freeList);
        } finally {
            stack.close();
        }
    }

    static long[] ssbo(VkDevice device, long allocator, MemoryStack stack, long bytes) {
        VkBufferCreateInfo bufferInfo = VkBufferCreateInfo.calloc(stack);
        bufferInfo.sType$Default();
        bufferInfo.size(bytes);
        bufferInfo.usage(VK12.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK12.VK_BUFFER_USAGE_TRANSFER_DST_BIT);

        VmaAllocationCreateInfo allocationInfo = VmaAllocationCreateInfo.calloc(stack);
        allocationInfo.usage(Vma.VMA_MEMORY_USAGE_AUTO);
        allocationInfo.flags(Vma.VMA_ALLOCATION_CREATE_HOST_ACCESS_SEQUENTIAL_WRITE_BIT);

        LongBuffer buffer = stack.mallocLong(1);
        PointerBuffer allocation = stack.mallocPointer(1);
        check(Vma.vmaCreateBuffer(allocator, bufferInfo, allocationInfo, buffer, allocation, null),
                "vmaCreateBuffer");
        return new long[]{buffer.get(0), allocation.get(0)};
    }
}
