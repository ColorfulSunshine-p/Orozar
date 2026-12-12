package dev.orozar.runtime.vulkan;

import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.GLSLang;
import org.lwjgl.util.shaderc.GLSLangInput;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

/** In-memory GLSL 460 -> SPIR-V 1.5 compilation via LWJGL's bundled glslang. */
public final class SpirvCompiler {

    private SpirvCompiler() {
    }

    public static byte[] compile(String glsl) {
        ByteBuffer source = MemoryUtil.memUTF8(glsl);
        long shader = 0L;
        long program = 0L;
        GLSLangInput input = GLSLangInput.calloc();
        try {
            input.stage(GLSLang.GLSLANG_STAGE_COMPUTE)
                    .client(GLSLang.GLSLANG_CLIENT_VULKAN)
                    .target_language(GLSLang.GLSLANG_TARGET_SPV_1_5)
                    .default_version(460)
                    .code(source);

            shader = GLSLang.glslang_shader_create(input);
            if (shader == 0L || !GLSLang.glslang_shader_parse(shader, input)) {
                throw new IllegalStateException("GLSL parse failed: " + GLSLang.glslang_shader_get_info_log(shader));
            }
            program = GLSLang.glslang_program_create();
            GLSLang.glslang_program_add_shader(program, shader);
            if (!GLSLang.glslang_program_link(program, 0)) {
                throw new IllegalStateException("SPIR-V link failed: " + GLSLang.glslang_program_get_info_log(program));
            }
            GLSLang.glslang_program_SPIRV_generate(program, GLSLang.GLSLANG_STAGE_COMPUTE);
            IntBuffer words = GLSLang.glslang_program_SPIRV_get_ptr(program);
            byte[] spirv = new byte[words.remaining() * Integer.BYTES];
            ByteBuffer.wrap(spirv).order(ByteOrder.nativeOrder()).asIntBuffer().put(words);
            return spirv;
        } finally {
            if (program != 0L) {
                GLSLang.glslang_program_delete(program);
            }
            if (shader != 0L) {
                GLSLang.glslang_shader_delete(shader);
            }
            input.free();
            MemoryUtil.memFree(source);
        }
    }

    public static boolean looksLikeSpirv(byte[] binary) {
        return binary != null && binary.length >= 20
                && binary[0] == 0x03 && binary[1] == 0x02 && binary[2] == 0x23 && binary[3] == 0x07;
    }
}
