package com.limelight;

import android.content.Context;
import android.content.Intent;

import com.limelight.computers.ComputerDatabaseManager;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.utils.PanelDriver;
import com.nautymac.picostereo.PicoAssistant;
import com.nautymac.picostereo.PicoAssistant.Refusal;

import java.util.List;
import java.util.Locale;

/**
 * What the headset's assistant can have the app do by voice. The list, with the descriptions the
 * assistant goes by, is src/pico/assistant.json; this ties each name to what it does. All of it
 * can be done with the app's own buttons too. Ending a program on the PC is left out on purpose.
 */
final class PicoActions {
    private PicoActions() {
    }

    static void register(Context context) {
        PicoAssistant.register("start_streaming", a -> start(context, a.text("computer"), a.text("program")));
        PicoAssistant.register("stop_streaming", a -> {
            if (!PanelDriver.stopStream()) {
                throw nothingStreams();
            }
            return "Disconnected. Programs on the computer keep running.";
        });
        PicoAssistant.register("set_3d_layout", a -> {
            switch (PanelDriver.chooseLayout(a.text("layout"))) {
                case PanelDriver.CHOSEN:
                    return "Done.";
                case PanelDriver.CONVERTING:
                    throw new Refusal("The headset is converting this stream to 3D, so it has no such layout.");
                case PanelDriver.UNKNOWN:
                    throw new Refusal("Choose flat, side_by_side or top_and_bottom.");
                default:
                    throw nothingStreams();
            }
        });
        PicoAssistant.register("set_screen_size", a -> {
            if (PanelDriver.activeScreen() == null) {
                throw nothingStreams();
            }
            if (!PanelDriver.activeScreen().changeSize(a.text("size"))) {
                throw new Refusal("No such size.");
            }
            return "Done.";
        });
        PicoAssistant.register("toggle_keyboard", a -> {
            if (PanelDriver.activeScreen() == null) {
                throw nothingStreams();
            }
            PanelDriver.activeScreen().toggleKeyboard();
            return "Done.";
        });
    }

    private static Refusal nothingStreams() {
        return new Refusal("Lumelight is not streaming. Start a stream first.");
    }

    private static String start(Context context, String computer, String program) throws Refusal {
        ComputerDatabaseManager known = new ComputerDatabaseManager(context);
        List<ComputerDetails> all;
        try {
            all = known.getAllComputers();
        } finally {
            known.close();
        }
        if (all.isEmpty()) {
            throw new Refusal("No computer is set up in Lumelight yet.");
        }
        ComputerDetails chosen = null;
        String wanted = computer.toLowerCase(Locale.ROOT);
        for (ComputerDetails one : all) {
            if (one.name == null) {
                continue;
            }
            String name = one.name.toLowerCase(Locale.ROOT);
            if (name.equals(wanted)) {
                chosen = one;
                break;
            }
            if (chosen == null && !wanted.isEmpty() && (name.contains(wanted) || wanted.contains(name))) {
                chosen = one;
            }
        }
        if (chosen == null) {
            if (all.size() > 1 || !wanted.isEmpty()) {
                throw new Refusal(wanted.isEmpty() ? "Several computers are set up. Which one?"
                        : "No computer of that name is set up in Lumelight.");
            }
            chosen = all.get(0);
        }
        // The way a home screen shortcut goes: it asks before it ends another program.
        Intent intent = new Intent(context, ShortcutTrampoline.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(AppView.UUID_EXTRA, chosen.uuid)
                .putExtra(Game.EXTRA_APP_NAME, program.isEmpty() ? "Desktop" : program);
        PicoAssistant.open(context, intent);
        return "Connecting.";
    }
}
