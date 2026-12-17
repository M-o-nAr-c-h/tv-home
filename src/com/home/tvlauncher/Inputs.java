package com.home.tvlauncher;

import android.content.Context;
import android.content.Intent;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The TV's inputs: all of them for the source picker, or the HDMI ones in use (Consoles row, Sources widget). */
final class Inputs {
    static final class Input {
        final String id, name, port;
        final boolean awake; // true: device on; false: device plugged in but in standby
        final Intent open;
        int type = TvInputInfo.TYPE_HDMI; // TvInputInfo.TYPE_*
        int state = TvInputManager.INPUT_STATE_CONNECTED;
        /** Your name for it (Sources settings), or null. */
        String custom;
        /** Your icon (an Icons type), or -1 for the screen's default. */
        int icon = -1;
        boolean hidden;

        /** Your name, else the HDMI-CEC device name or the port. */
        String title() { return custom != null ? custom : name; }

        Input(String id, String name, String port, boolean awake) {
            this.id = id; this.name = name; this.port = port; this.awake = awake;
            this.open = new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(id))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
    }

    private Inputs() { }

    /** Every input on the TV for the source picker: the TV tuner first, then HDMI 1-4, used or not; hidden ones left out. */
    static List<Input> all(Context c) {
        return all(c, false);
    }

    /** As all(c), in your order and with your names; keepHidden for the Sources settings page. */
    static List<Input> all(Context c, boolean keepHidden) {
        List<Input> out = raw(c);
        SourcePrefs.load(c).apply(out, keepHidden);
        return out;
    }

    private static List<Input> raw(Context c) {
        List<Input> out = new ArrayList<>();
        try {
            TvInputManager m = (TvInputManager) c.getSystemService(Context.TV_INPUT_SERVICE);
            if (m == null) return out;
            List<TvInputInfo> list = m.getTvInputList();
            Map<String, String> deviceName = new HashMap<>();
            for (TvInputInfo i : list) {
                if (i.getParentId() != null) {
                    CharSequence l = i.loadCustomLabel(c);
                    if (l == null) l = i.loadLabel(c);
                    if (l != null) deviceName.put(i.getParentId(), l.toString());
                }
            }
            // The TV's own tuner: a system "tuner" from the same service as the HDMI ports (on this TCL the
            // AirPlay receiver also calls itself a system tuner and is listed first); else the first system one.
            java.util.Set<String> hwPkgs = new java.util.HashSet<>();
            for (TvInputInfo i : list) if (i.isPassthroughInput() && i.getServiceInfo() != null) hwPkgs.add(i.getServiceInfo().packageName);
            String tunerId = null;
            for (TvInputInfo i : list) {
                if (i.getType() != TvInputInfo.TYPE_TUNER || i.getParentId() != null || i.getServiceInfo() == null) continue;
                boolean system = (i.getServiceInfo().applicationInfo.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0;
                if (!system) continue;
                if (hwPkgs.contains(i.getServiceInfo().packageName)) { tunerId = i.getId(); break; }
                if (tunerId == null) tunerId = i.getId();
            }
            for (TvInputInfo i : list) {
                if (i.getParentId() != null) continue;
                int t = i.getType();
                boolean tuner = t == TvInputInfo.TYPE_TUNER;
                if (!tuner && !i.isPassthroughInput()) continue; // hardware inputs only, not app channels
                if (tuner && !i.getId().equals(tunerId)) continue; // apps and receivers add "tuners" too; keep the TV's
                String port = String.valueOf(i.loadLabel(c));
                CharSequence custom = i.loadCustomLabel(c);
                boolean generic = custom == null || custom.length() == 0 || custom.toString().equals(port)
                        || custom.toString().matches("(?i)(input( source)?|source|hdmi)\\s*\\d*");
                String name = deviceName.containsKey(i.getId()) ? deviceName.get(i.getId())
                        : tuner ? "TV" : generic ? port : custom.toString();
                int state = m.getInputState(i.getId());
                Input in = new Input(i.getId(), name, port, state == TvInputManager.INPUT_STATE_CONNECTED);
                in.type = t;
                in.state = state;
                out.add(in);
            }
            Collections.sort(out, (x, y) -> {
                boolean tx = x.type == TvInputInfo.TYPE_TUNER, ty = y.type == TvInputInfo.TYPE_TUNER;
                if (tx != ty) return tx ? -1 : 1;
                return x.port.compareToIgnoreCase(y.port);
            });
        } catch (Exception e) {
            android.util.Log.w("TVHome", "inputs: " + e);
        }
        return out;
    }

    static List<Input> hdmi(Context c) {
        List<Input> out = new ArrayList<>();
        try {
            TvInputManager m = (TvInputManager) c.getSystemService(Context.TV_INPUT_SERVICE);
            if (m == null) return out;
            List<TvInputInfo> all = m.getTvInputList();
            // A device found over HDMI-CEC shows up as a child of its port; use its name for the port.
            Map<String, String> deviceName = new HashMap<>();
            for (TvInputInfo i : all) {
                if (i.getParentId() != null) {
                    CharSequence l = i.loadCustomLabel(c);
                    if (l == null) l = i.loadLabel(c);
                    if (l != null) deviceName.put(i.getParentId(), l.toString());
                }
            }
            for (TvInputInfo i : all) {
                if (i.getType() != TvInputInfo.TYPE_HDMI || i.getParentId() != null) continue;
                int state = m.getInputState(i.getId());
                // Only inputs with a device switched on: this TCL reports empty ports as "standby",
                // so standby can't be told apart from nothing plugged in.
                if (state != TvInputManager.INPUT_STATE_CONNECTED) continue;
                String port = String.valueOf(i.loadLabel(c));
                CharSequence custom = i.loadCustomLabel(c);
                // TCL names its ports "Input Source 4" etc.; that says nothing, so keep "HDMI 1" then
                boolean generic = custom == null || custom.length() == 0 || custom.toString().equals(port)
                        || custom.toString().matches("(?i)(input( source)?|source|hdmi)\\s*\\d*");
                String name = deviceName.containsKey(i.getId()) ? deviceName.get(i.getId())
                        : generic ? port : custom.toString();
                out.add(new Input(i.getId(), name, port, state == TvInputManager.INPUT_STATE_CONNECTED));
            }
            Collections.sort(out, (x, y) -> x.port.compareToIgnoreCase(y.port));
        } catch (Exception e) {
            android.util.Log.w("TVHome", "HDMI inputs: " + e);
        }
        SourcePrefs.load(c).apply(out, false);
        return out;
    }
}
