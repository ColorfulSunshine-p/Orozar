package dev.orozar.mixin;

import dev.orozar.OrozarBootstrap;
import dev.orozar.runtime.OrozarRuntime;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Registers /orozar via vanilla Brigadier — no Fabric API required. */
@Mixin(Commands.class)
public abstract class CommandsMixin {

    @Inject(method = "<init>", at = @At("TAIL"))
    private void orozar$registerCommands(CallbackInfo ci) {
        Commands commands = (Commands) (Object) this;
        commands.getDispatcher().register(Commands.literal("orozar")
                .executes(context -> reply(context.getSource(), OrozarRuntime.get().status()))
                .then(Commands.literal("status")
                        .executes(context -> reply(context.getSource(), OrozarRuntime.get().status())))
                .then(Commands.literal("reload")
                        .executes(context -> {
                            OrozarRuntime.get().reload();
                            return reply(context.getSource(), "Config reloaded.");
                        }))
                .then(Commands.literal("backend")
                        .then(Commands.literal("auto")
                                .executes(context -> reply(context.getSource(),
                                        OrozarRuntime.get().setBackend("auto"))))
                        .then(Commands.literal("vulkan")
                                .executes(context -> reply(context.getSource(),
                                        OrozarRuntime.get().setBackend("vulkan"))))
                        .then(Commands.literal("cpu")
                                .executes(context -> reply(context.getSource(),
                                        OrozarRuntime.get().setBackend("cpu"))))));
    }

    private static int reply(net.minecraft.commands.CommandSourceStack source, String message) {
        OrozarBootstrap.init();
        source.sendSuccess(() -> Component.literal(message), false);
        return 1;
    }
}
