package de.gymos.compactpilot;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
import android.os.PowerManager;
import java.util.Arrays;

/** Before initialization keep the existing conservative Standard floor, not a released compact threshold. */
final class PilotResources {
    static String evaluate(boolean arm, boolean lowRam, long total, long available, long threshold, boolean pressure, int thermal, boolean allocated) {
        if(!arm) return "unsupported_arch";
        if(lowRam) return "low_ram_device";
        if(total<=0||available<0||available>total||threshold<0||threshold>total||thermal < -1 || thermal > 6) return "resource_unknown";
        if(total<PilotSpec.MIN_TOTAL) return "total_ram";
        if(pressure) return "low_memory";
        if(thermal>=3) return "thermal_severe";
        if(available<Math.max(threshold,allocated?PilotSpec.ABORT_AVAILABLE:PilotSpec.MIN_AVAILABLE)) return "available_ram";
        return null;
    }
    static String check(Context context,boolean allocated) {
        if (BuildConfig.SYNTHETIC_LAB) return "synthetic_only";
        try {
            ActivityManager am=context.getSystemService(ActivityManager.class);
            if(am==null)return "resource_unknown";
            ActivityManager.MemoryInfo info=new ActivityManager.MemoryInfo(); am.getMemoryInfo(info);
            int thermal=-1;
            if(Build.VERSION.SDK_INT>=29){ PowerManager pm=context.getSystemService(PowerManager.class); if(pm==null)return "resource_unknown"; thermal=pm.getCurrentThermalStatus(); if(thermal<0)return "resource_unknown"; }
            return evaluate(android.os.Process.is64Bit() && Arrays.asList(Build.SUPPORTED_64_BIT_ABIS).contains("arm64-v8a"),am.isLowRamDevice(),info.totalMem,info.availMem,info.threshold,info.lowMemory,thermal,allocated);
        }catch(RuntimeException ignored){return "resource_unknown";}
    }
}
