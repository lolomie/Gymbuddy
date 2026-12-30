package de.gymos.compactpilot;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class PilotEntryTest {
    private static View find(View view,String text){
        if(view instanceof TextView && text.contentEquals(((TextView)view).getText()))return view;
        if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View result=find(group.getChildAt(i),text);if(result!=null)return result;}}
        return null;
    }
    @Test public void recreationDoesNotRestoreConsent() {
        try (androidx.test.core.app.ActivityScenario<PilotActivity> scenario=androidx.test.core.app.ActivityScenario.launch(PilotActivity.class)) {
            scenario.onActivity(a->{View root=a.getWindow().getDecorView();CheckBox consent=(CheckBox)find(root,"Ich möchte diesen isolierten synthetischen Test bewusst ausführen.");assertNotNull(consent);consent.setChecked(true);assertTrue(find(root,"Einmal testen: RIR").isEnabled());});
            scenario.recreate();
            scenario.onActivity(a->{View root=a.getWindow().getDecorView();CheckBox consent=(CheckBox)find(root,"Ich möchte diesen isolierten synthetischen Test bewusst ausführen.");assertNotNull(consent);assertFalse(consent.isChecked());assertFalse(find(root,"Einmal testen: RIR").isEnabled());});
        }
    }
    @Test public void consentAndSeparatePackageNoNetwork() throws Exception {
        var instrumentation=InstrumentationRegistry.getInstrumentation();var ctx=instrumentation.getTargetContext();
        assertEquals("de.gymos.compactpilot",ctx.getPackageName());
        assertEquals(PackageManager.PERMISSION_DENIED,ctx.checkSelfPermission("android.permission.INTERNET"));
        assertEquals("de.gymos.compactpilot:compactai",ctx.getPackageManager().getServiceInfo(new android.content.ComponentName(ctx,CompactPilotService.class),0).processName);
        assertFalse(ctx.getPackageManager().getServiceInfo(new android.content.ComponentName(ctx,CompactPilotService.class),0).exported);
        Activity a=instrumentation.startActivitySync(new Intent(ctx,PilotActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try{instrumentation.runOnMainSync(()->{
            View root=a.getWindow().getDecorView();
            Button test=(Button)find(root,"Einmal testen: RIR");
            Button importer=(Button)find(root,"Geprüfte Modelldatei auswählen");
            CheckBox consent=(CheckBox)find(root,"Ich möchte diesen isolierten synthetischen Test bewusst ausführen.");
            assertNotNull(test);assertNotNull(importer);assertNotNull(consent);assertFalse(test.isEnabled());assertFalse(importer.isEnabled());
            consent.setChecked(true);assertTrue(test.isEnabled());assertTrue(importer.isEnabled());
            assertTrue(BuildConfig.SYNTHETIC_LAB);test.performClick();
            assertNotNull(find(root,"Vorprüfung nicht bestanden: synthetic_only"));
            consent.setChecked(false);assertFalse(test.isEnabled());assertFalse(importer.isEnabled());
        });}finally{instrumentation.runOnMainSync(a::finish);}
    }
}
