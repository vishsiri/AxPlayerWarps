package com.artillexstudios.axplayerwarps.utils;

import com.artillexstudios.axapi.utils.StringUtils;
import com.artillexstudios.axplayerwarps.AxPlayerWarps;
import io.github.projectunified.unidialog.core.dialog.Dialog;
import io.github.projectunified.unidialog.core.payload.DialogPayload;
import io.github.projectunified.unidialog.paper.PaperDialogManager;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import static com.artillexstudios.axplayerwarps.AxPlayerWarps.CONFIG;

public class DialogUtils {
    private static final String ACTION_CONFIRM = "confirm";
    private static final String ACTION_CANCEL = "cancel";
    private static final String ACTION_SUBMIT_INPUT = "submit_input";
    private static final String INPUT_VALUE = "value";

    private static final Map<UUID, Runnable> pendingConfirms = new ConcurrentHashMap<>();
    private static final Map<UUID, Consumer<String>> pendingInputs = new ConcurrentHashMap<>();
    private static PaperDialogManager manager;
    private static boolean available;

    public static void init() {
        if (!CONFIG.getBoolean("dialogs.enabled", true)) {
            return;
        }

        try {
            manager = new PaperDialogManager(AxPlayerWarps.getInstance(), "axplayerwarps", StringUtils::format);
            manager.register();
            manager.registerCustomAction(ACTION_CONFIRM, DialogUtils::handleConfirm);
            manager.registerCustomAction(ACTION_CANCEL, DialogUtils::handleCancel);
            manager.registerCustomAction(ACTION_SUBMIT_INPUT, DialogUtils::handleInput);
            available = true;
        } catch (Throwable throwable) {
            available = false;
            manager = null;
        }
    }

    public static void disable() {
        if (manager != null) {
            try {
                manager.unregister();
            } catch (Throwable ignored) {
            }
        }
        pendingConfirms.clear();
        pendingInputs.clear();
        available = false;
        manager = null;
    }

    public static boolean openConfirm(Player player, String title, List<String> body, String confirmLabel, String cancelLabel, Runnable onConfirm) {
        return openConfirm(player, title, body, confirmLabel, cancelLabel, onConfirm, () -> {});
    }

    public static boolean openConfirm(Player player, String title, List<String> body, String confirmLabel, String cancelLabel, Runnable onConfirm, Runnable onOpenFailure) {
        if (!isAvailable()) {
            return false;
        }

        try {
            pendingConfirms.put(player.getUniqueId(), onConfirm);
            FoliaScheduler.run(player, () -> {
                try {
                    var dialog = manager.createConfirmationDialog()
                            .title(title)
                            .canCloseWithEscape(true)
                            .pause(false)
                            .afterAction(Dialog.AfterAction.CLOSE)
                            .yesAction(action -> action.label(confirmLabel).width(150).dynamicCustom(ACTION_CONFIRM))
                            .noAction(action -> action.label(cancelLabel).width(150).dynamicCustom(ACTION_CANCEL));

                    for (String line : body) {
                        dialog.body(builder -> builder.text().text(line).width(320));
                    }

                    dialog.opener().open(player.getUniqueId());
                } catch (Throwable throwable) {
                    pendingConfirms.remove(player.getUniqueId());
                    onOpenFailure.run();
                }
            });
            return true;
        } catch (Throwable throwable) {
            pendingConfirms.remove(player.getUniqueId());
            return false;
        }
    }

    public static boolean openTextInput(Player player, String title, String label, String initial, int maxLength, Consumer<String> onSubmit) {
        if (!isAvailable()) {
            return false;
        }

        try {
            pendingInputs.put(player.getUniqueId(), onSubmit);
            FoliaScheduler.run(player, () -> {
                try {
                    manager.createMultiActionDialog()
                            .title(title)
                            .canCloseWithEscape(true)
                            .pause(false)
                            .afterAction(Dialog.AfterAction.CLOSE)
                            .body(builder -> builder.text().text(label).width(320))
                            .input(INPUT_VALUE, input -> input.textInput()
                                    .label(label)
                                    .initial(initial == null ? "" : initial)
                                    .maxLength(maxLength)
                                    .width(320))
                            .columns(2)
                            .action(action -> action.label(AxPlayerWarps.LANG.getString("dialogs.submit", "Submit")).width(150).dynamicCustom(ACTION_SUBMIT_INPUT))
                            .exitAction(action -> action.label(AxPlayerWarps.LANG.getString("dialogs.cancel", "Cancel")).width(150).dynamicCustom(ACTION_CANCEL))
                            .opener()
                            .open(player.getUniqueId());
                } catch (Throwable throwable) {
                    pendingInputs.remove(player.getUniqueId());
                }
            });
            return true;
        } catch (Throwable throwable) {
            pendingInputs.remove(player.getUniqueId());
            return false;
        }
    }

    public static boolean isAvailable() {
        return available && manager != null;
    }

    private static void handleConfirm(DialogPayload payload) {
        Runnable runnable = pendingConfirms.remove(payload.owner());
        if (runnable == null) {
            return;
        }
        pendingInputs.remove(payload.owner());
        Player player = AxPlayerWarps.getInstance().getServer().getPlayer(payload.owner());
        if (player == null) {
            return;
        }
        FoliaScheduler.run(player, runnable);
    }

    private static void handleCancel(DialogPayload payload) {
        pendingConfirms.remove(payload.owner());
        pendingInputs.remove(payload.owner());
    }

    private static void handleInput(DialogPayload payload) {
        Consumer<String> consumer = pendingInputs.remove(payload.owner());
        if (consumer == null) {
            return;
        }
        pendingConfirms.remove(payload.owner());
        Player player = AxPlayerWarps.getInstance().getServer().getPlayer(payload.owner());
        if (player == null) {
            return;
        }
        String value = payload.textValue(INPUT_VALUE);
        FoliaScheduler.run(player, () -> consumer.accept(value == null ? "" : value));
    }
}
