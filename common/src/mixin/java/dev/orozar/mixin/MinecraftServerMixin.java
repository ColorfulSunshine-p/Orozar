package dev.orozar.mixin;

import dev.orozar.OrozarBootstrap;
import dev.orozar.runtime.OrozarRuntime;
import net.minecraft.SystemReport;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Appends the Orozar engine section to crash/system reports. */
@Mixin(MinecraftServer.class)
public final class MinecraftServerMixin {

    @Inject(method = "fillSystemReport", at = @At("TAIL"))
    private void orozar$fillSystemReport(SystemReport report,
                                         CallbackInfoReturnable<SystemReport> ci) {
        OrozarBootstrap.init();
        StringBuilder section = new StringBuilder();
        OrozarRuntime.get().appendSystemReport(section);
        report.setDetail("Orozar", section.toString().trim());
    }
}
