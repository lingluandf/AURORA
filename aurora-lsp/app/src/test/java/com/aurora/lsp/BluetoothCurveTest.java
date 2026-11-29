package com.aurora.lsp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Tests for the Bluetooth curve selection.
 *
 * <p>The feature is one branch: on a Bluetooth route a chosen preset wins, everywhere else it must
 * be completely invisible. Both halves are asserted, because a branch that leaks would change the
 * speaker curve for everyone who ever picked a Bluetooth preset.
 */
public class BluetoothCurveTest {

    private static AuroraEngine.Config config() {
        AuroraEngine.Config c = new AuroraEngine.Config();
        c.enabled = true;
        c.preset = "flat";
        c.strength = 100;
        return c;
    }

    private static AuroraEngine.SessionInfo route(int deviceType) {
        return new AuroraEngine.SessionInfo(1, -1, deviceType, null);
    }

    @Test
    public void bluetoothRoutesAreRecognised() {
        assertTrue(AuroraEngine.isBluetooth(android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP));
        assertTrue(AuroraEngine.isBluetooth(android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO));
        assertTrue(AuroraEngine.isBluetooth(android.media.AudioDeviceInfo.TYPE_BLE_HEADSET));
        assertTrue(AuroraEngine.isBluetooth(android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER));
        assertFalse(AuroraEngine.isBluetooth(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER));
        assertFalse(AuroraEngine.isBluetooth(android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES));
        assertFalse(AuroraEngine.isBluetooth(-1));
    }

    @Test
    public void chosenCurveAppliesOnlyOnBluetooth() {
        AuroraEngine.Config c = config();
        c.btPreset = "punch";
        int a2dp = android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP;
        int speaker = android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;

        float[] onBt = AuroraEngine.buildGains(c, route(a2dp), 100);
        float[] onSpeaker = AuroraEngine.buildGains(c, route(speaker), 100);

        // "punch" is bass forward, the flat default is not: the two must not be the same curve.
        assertTrue("the chosen curve must reach the Bluetooth route", onBt[0] > 0.5f);
        assertEquals("the speaker route keeps the flat preset", 0f, onSpeaker[0], 0.01f);
    }

    @Test
    public void emptyChoiceFollowsTheMainCurve() {
        AuroraEngine.Config c = config();
        c.btPreset = "";
        int a2dp = android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP;
        float[] onBt = AuroraEngine.buildGains(c, route(a2dp), 100);
        float[] onSpeaker = AuroraEngine.buildGains(
                c, route(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER), 100);
        // The Bluetooth route keeps its own -2 dB low trim whatever curve is chosen; every other
        // band must be identical to the speaker route, which is what "follow" means.
        for (int i = 1; i < onBt.length; i++) {
            assertEquals("band " + i + " must follow the main curve", onSpeaker[i], onBt[i], 0.01f);
        }
        assertEquals("only the documented low trim may differ", onSpeaker[0] - 2f, onBt[0], 0.01f);
    }

    @Test
    public void perAppAssignmentStillWins() {
        AuroraEngine.Config c = config();
        c.btPreset = "punch";
        c.appMap.put("com.example.player", "vocal");
        AuroraEngine.SessionInfo info = new AuroraEngine.SessionInfo(
                1, -1, android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "com.example.player");
        float[] out = AuroraEngine.buildGains(c, info, 100);
        // "vocal" cuts the bass hard; "punch" lifts it. An explicit app assignment must win.
        assertTrue("an app assignment outranks the Bluetooth preset", out[0] < 0f);
    }
}