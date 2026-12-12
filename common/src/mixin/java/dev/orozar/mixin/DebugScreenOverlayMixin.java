package dev.orozar.mixin;

import dev.orozar.OrozarBootstrap;
import dev.orozar.runtime.OrozarRuntime;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Appends hardware-classified Orozar telemetry to the F3 line list. */
@Mixin(DebugScreenOverlay.class)
public final class DebugScreenOverlayMixin {

    @Inject(method = "extractLines", at = @At("TAIL"))
    private void orozar$appendTelemetry(GuiGraphicsExtractor extractor, List<String> lines,
                                        boolean detailed, int maxSpacing, CallbackInfo ci) {
        if (!OrozarBootstrap.config().isExposeF3Overlay()) {
            return;
        }
        lines.add(OrozarRuntime.get().telemetryLine());
    }
}
