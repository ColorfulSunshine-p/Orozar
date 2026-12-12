package dev.orozar.mixin;

import dev.orozar.OrozarBootstrap;
import dev.orozar.compiler.ast.AstExtractor;
import dev.orozar.runtime.OrozarRuntime;
import net.minecraft.world.level.levelgen.RandomState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Unobfuscated hook: compiles the real vanilla NoiseRouter.finalDensity into
 * OIR synchronously and starts asynchronous Vulkan pipeline warmup.
 */
@Mixin(RandomState.class)
public final class RandomStateMixin {

    @Inject(method = "<init>", at = @At("TAIL"))
    private void orozar$onConstructed(CallbackInfo ci) {
        OrozarBootstrap.init();
        Object router = AstExtractor.readField(this, "router");
        Object root = AstExtractor.read(router, "finalDensity");
        Object compiler = AstExtractor.readField(this, "densityFunctionCompiler");
        Object context = AstExtractor.readField(compiler, "context");
        OrozarRuntime.get().installWorldgen(root, context);
    }
}
