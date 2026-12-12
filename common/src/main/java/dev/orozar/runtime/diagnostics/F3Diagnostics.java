package dev.orozar.runtime.diagnostics;

import dev.orozar.runtime.vulkan.AdapterClass;
import dev.orozar.runtime.parity.IntervalGuard;

/** Hardware-classified telemetry for the F3 overlay and crash reports. */
public final class F3Diagnostics {

    private F3Diagnostics() {
    }

    public static String line(String version, String backend, AdapterClass adapter,
                              String device, String mode, int batch, double dispatchMs,
                              int memoryMb, int memoryCapMb) {
        return "[Orozar " + version + "] " + backend + " " + adapter.badge() + " "
                + device + " | " + mode + " | Batch: " + batch + " (" + String.format("%.2f", dispatchMs)
                + "ms) | " + adapter.poolLabel() + ": " + memoryMb + "/" + memoryCapMb + " MB";
    }

    public static void appendSystemReport(StringBuilder out, String backend,
                                          AdapterClass adapter, String device,
                                          boolean uuidMatched, String bridges,
                                          String shaderProfile, IntervalGuard guard,
                                          long deviceLostEvents) {
        out.append("-- Orozar Worldgen Compute Engine --\n");
        out.append("  Active Backend: ").append(backend)
                .append(" (AdapterClass: ").append(adapter.name()).append(")\n");
        out.append("  Selected Adapter: ").append(adapter.badge()).append(' ').append(device)
                .append(" (Physical UUID Matched Renderer: ").append(uuidMatched).append(")\n");
        out.append("  Active Mod Bridges: ").append(bridges).append('\n');
        out.append("  Shader & SRAM Profile: ").append(shaderProfile).append('\n');
        out.append("  Precision & Health: ").append(guard.diagnostics())
                .append(", DeviceLostEvents=").append(deviceLostEvents).append('\n');
    }
}
